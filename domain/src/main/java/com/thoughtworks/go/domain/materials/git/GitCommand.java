/*
 * Copyright Thoughtworks, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.thoughtworks.go.domain.materials.git;

import com.thoughtworks.go.config.materials.git.GitMaterialConfig;
import com.thoughtworks.go.config.materials.git.RefSpecHelper;
import com.thoughtworks.go.domain.materials.Modification;
import com.thoughtworks.go.domain.materials.Revision;
import com.thoughtworks.go.domain.materials.SCMCommand;
import com.thoughtworks.go.domain.materials.mercurial.StringRevision;
import com.thoughtworks.go.util.Dates;
import com.thoughtworks.go.util.NamedProcessTag;
import com.thoughtworks.go.util.command.*;
import org.apache.commons.io.FileUtils;
import org.jetbrains.annotations.TestOnly;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.helpers.MessageFormatter;

import java.io.File;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.thoughtworks.go.config.materials.git.GitMaterial.UNSHALLOW_TRYOUT_STEP;
import static com.thoughtworks.go.config.materials.git.RefSpecHelper.REFS_HEADS;
import static com.thoughtworks.go.domain.materials.ModifiedAction.parseGitAction;
import static com.thoughtworks.go.util.ExceptionUtils.bomb;
import static com.thoughtworks.go.util.SupplierUtils.memoize;
import static com.thoughtworks.go.util.command.ProcessOutputStreamConsumer.inMemoryConsumer;
import static java.lang.String.format;
import static java.lang.String.join;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apache.commons.lang3.StringUtils.defaultIfBlank;

public class GitCommand extends SCMCommand {
    public static final String GIT_CLEAN_KEEP_IGNORED_FILES_FLAG = "toggle.agent.git.clean.keep.ignored.files";
    public static final String GIT_SUBMODULE_ALLOW_FILE_PROTOCOL = "toggle.agent.git.submodule.allow.file.protocol";

    private static final Logger LOG = LoggerFactory.getLogger(GitCommand.class);
    // The git on the PATH is not expected to change while the JVM is running. Failures are not memoized.
    private static final Supplier<GitVersion> VERSION = memoize(() -> GitVersion.parse(
        CommandLine.createCommandLine("git").withEncoding(UTF_8).withArgs("version")
            .runOrBomb(new NamedProcessTag("git version check")).outputAsString()
    ));

    private static final Pattern GIT_SUBMODULE_STATUS_PATTERN = Pattern.compile("^.[0-9a-fA-F]{40} (.+?)( \\(.+\\))?$");
    private static final Pattern GIT_SUBMODULE_URL_PATTERN = Pattern.compile("^submodule\\.(.+)\\.url (.+)$");
    private static final Pattern GIT_DIFF_TREE_PATTERN = Pattern.compile("^(.)\\s+(.+)$");

    private final File workingDir;
    private final List<SecretRedactor> secrets;
    private final String branch;
    private final boolean isSubmodule;

    public GitCommand(String materialFingerprint, File workingDir, String branch, boolean isSubmodule, List<SecretRedactor> secrets) {
        super(materialFingerprint);
        this.workingDir = workingDir;
        this.secrets = secrets != null ? secrets : new ArrayList<>();
        this.branch = defaultIfBlank(branch, GitMaterialConfig.DEFAULT_BRANCH);
        this.isSubmodule = isSubmodule;
    }

    private static boolean hasExactlyOneMatchingBranch(ConsoleResult branchList) {
        return branchList.output().size() == 1;
    }

    public String localBranch() {
        return RefSpecHelper.localBranch(branch);
    }

    public String remoteBranch() {
        return RefSpecHelper.remoteBranch(RefSpecHelper.expandRefSpec(branch));
    }

    public String fullUpstreamRef() {
        return RefSpecHelper.fullUpstreamRef(branch);
    }

    public String expandRefSpec() {
        return RefSpecHelper.expandRefSpec(branch);
    }

    public boolean hasRefSpec() {
        return RefSpecHelper.hasRefSpec(branch);
    }

    public String getConfigValue(String key) {
        return runOrBomb(git_C().withArgs("config", "--get-all", key)).outputAsString();
    }

    public int cloneWithNoCheckout(ConsoleOutputStreamConsumer outputStreamConsumer, String url) {
        CommandLine gitClone = cloneCommand()
            .when(!hasRefSpec(), git -> git.withArgs("--branch", branch))
            .withArg("--no-checkout")
            .withArg(new UrlArgument(url))
            .withArg(workingDir.getAbsolutePath());

        if (!hasRefSpec()) {
            return run(gitClone, outputStreamConsumer);
        }

        final String abbrevBranch = localBranch();
        final String fullLocalRef = abbrevBranch.startsWith("refs/") ? abbrevBranch : REFS_HEADS + abbrevBranch;

        return runCascade(outputStreamConsumer,
            gitClone,
            git_C().withArgs("config", "--replace-all", "remote.origin.fetch", "+" + expandRefSpec()),
            git_C().withArgs("fetch", "--prune", "--recurse-submodules=no"),
            // Enter a detached head state without updating/restoring files in the workspace.
            // This covers an edge-case where the destination ref is the same as the default
            // branch, which would otherwise cause `git branch -f <local-ref> <remote-ref>` to
            // fail when local-ref == current-ref.
            git_C().withArgs("update-ref", "--no-deref", "HEAD", "HEAD"),
            // Important to create a "real" local branch and not just use `symbolic-ref`
            // to update HEAD in order to ensure that GitMaterial#isBranchEqual() passes;
            // failing this check will cause the working directory to be obliterated and we
            // will re-clone the given repository every time. Yikes!
            git_C().withArgs("branch", "-f", abbrevBranch, remoteBranch()),
            git_C().withArgs("symbolic-ref", "HEAD", fullLocalRef)
        );
    }

    @TestOnly
    public int clone(ConsoleOutputStreamConsumer outputStreamConsumer, String url) {
        return clone(outputStreamConsumer, url, Integer.MAX_VALUE);
    }

    // Clone repository from url with specified depth.
    // Special depth 2147483647 (Integer.MAX_VALUE) are treated as full clone
    public int clone(ConsoleOutputStreamConsumer outputStreamConsumer, String url, int depth) {
        CommandLine gitClone = cloneCommand()
            .when(!hasRefSpec(), git -> git.withArgs("--branch", branch))
            .when(depth < Integer.MAX_VALUE, git -> git.withArg(format("--depth=%s", depth)))
            .withArg(new UrlArgument(url)).withArg(workingDir.getAbsolutePath());

        if (!hasRefSpec()) {
            return run(gitClone, outputStreamConsumer);
        }

        return runCascade(outputStreamConsumer,
            gitClone,
            git_C().withArgs("config", "--replace-all", "remote.origin.fetch", "+" + expandRefSpec()),
            git_C().withArgs("fetch", "--prune", "--recurse-submodules=no"),
            git_C().withArgs("checkout", "-B", localBranch(), remoteBranch())
        );
    }

    public List<Modification> latestModification() {
        return gitLog("-1", "--date=iso-strict", "--no-decorate", "--pretty=medium", "--no-color", remoteBranch());

    }

    public List<Modification> modificationsSince(Revision revision) {
        return gitLog("--date=iso-strict", "--no-decorate", "--pretty=medium", "--no-color", format("%s..%s", revision.getRevision(), remoteBranch()));
    }

    public void resetWorkingDir(ConsoleOutputStreamConsumer outputStreamConsumer, Revision revision, boolean shallow) {
        log(outputStreamConsumer, "Reset working directory {}", workingDir);
        cleanUnversionedFiles(outputStreamConsumer);

        if (mayHaveSubmoduleState()) {
            removeSubmoduleSectionsFromGitConfig(outputStreamConsumer);
        }

        resetHard(outputStreamConsumer, revision);

        if (mayHaveSubmoduleState()) {
            // Needed only for sub-modules: "git reset --hard" leaves behind the working copies of any sub-modules
            // which are not in the revision. Otherwise, all unversioned files were already cleaned before the reset.
            cleanUnversionedFiles(outputStreamConsumer);
            resetSubmodules(outputStreamConsumer, shallow);
            cleanSubmoduleUnversionedFiles(outputStreamConsumer);
        }
    }

    private void resetSubmodules(ConsoleOutputStreamConsumer outputStreamConsumer, boolean shallow) {
        try {
            resetModifiedAndUnversionedFilesInSubmodules(outputStreamConsumer);
            updateSubmoduleWithInit(outputStreamConsumer, shallow);
        } catch (RuntimeException e) {
            if (!declaresSubmodules()) {
                throw e;
            }
            // Submodules can be left in a state git cannot update from, e.g. if a previous "git submodule update" was
            // interrupted after cloning a submodule but before checking it out. De-initialising removes the submodule
            // working trees while retaining their repositories within .git/modules, so they can be re-populated.
            LOG.warn("Failed to update git sub-modules in [{}]; de-initialising them and retrying", workingDir, e);
            log(outputStreamConsumer, "Failed to update git sub-modules; de-initialising them and retrying");
            try {
                deinitAllSubmodules(outputStreamConsumer);
                updateSubmoduleWithInit(outputStreamConsumer, shallow);
            } catch (RuntimeException retryFailure) {
                retryFailure.addSuppressed(e);
                throw retryFailure;
            }
        }
    }

    private void deinitAllSubmodules(ConsoleOutputStreamConsumer outputStreamConsumer) {
        log(outputStreamConsumer, "De-initialising all git sub-modules");
        int result = run(gitWd().withArgs("submodule", "deinit", "--force", "--all"), outputStreamConsumer);
        if (result != 0) {
            throw new RuntimeException(format("git submodule deinit failed for [%s]", this.workingDir));
        }
    }

    public void resetHard(ConsoleOutputStreamConsumer outputStreamConsumer, Revision revision) {
        log(outputStreamConsumer, "Updating working copy to revision {}", revision.getRevision());
        String[] args = new String[]{"reset", "--hard", revision.getRevision()};
        CommandLine gitCmd = gitWd().withArgs(args);
        int result = run(gitCmd, outputStreamConsumer);
        if (result != 0) {
            throw new RuntimeException(format("git reset failed for [%s]", this.workingDir));
        }
    }

    @TestOnly
    public void fetchAndResetToHead(ConsoleOutputStreamConsumer outputStreamConsumer, boolean shallow) {
        fetch(outputStreamConsumer);
        resetWorkingDir(outputStreamConsumer, new StringRevision(remoteBranch()), shallow);
    }

    public void updateSubmoduleWithInit(ConsoleOutputStreamConsumer outputStreamConsumer, boolean shallow) {
        if (!declaresSubmodules()) {
            return;
        }
        log(outputStreamConsumer, "Updating git sub-modules");

        String[] initArgs = new String[]{"submodule", "init"};
        CommandLine initCmd = gitWd().withArgs(initArgs);
        runOrBomb(initCmd);

        submoduleSync();

        if (shallow) {
            tryToShallowUpdateSubmodules();
        } else {
            updateSubmodule();
        }
    }

    public UrlArgument workingRepositoryUrl() {
        String[] args = new String[]{"config", "remote.origin.url"};
        CommandLine gitConfig = gitWd().withArgs(args);

        return new UrlArgument(runOrBomb(gitConfig).outputForDisplay().getFirst());
    }

    public void checkConnection(UrlArgument repoUrl) {
        final String ref = fullUpstreamRef();
        final CommandLine commandLine = git().withArgs("ls-remote", "--").withArg(repoUrl).withArg(ref);
        final ConsoleResult result = commandLine.runOrBomb(new NamedProcessTag(repoUrl.forDisplay()));

        if (!hasExactlyOneMatchingBranch(result)) {
            throw new CommandLineException(format("The ref %s could not be found.", ref));
        }
    }

    public GitVersion version() {
        return VERSION.get();
    }

    @TestOnly
    public void add(File fileToAdd) {
        String[] args = new String[]{"add", "--", fileToAdd.getName()};
        CommandLine gitAdd = gitWd().withArgs(args);
        runOrBomb(gitAdd);
    }

    @TestOnly
    public void commit(String message) {
        String[] args = new String[]{"commit", "-m", message};
        CommandLine gitCommit = gitWd().withArgs(args);
        runOrBomb(gitCommit);
    }

    @TestOnly
    public void commitOnDate(String message, Instant commitDate) {
        CommandLine gitCmd = gitWd().withArgs("commit", "--date", Dates.formatIso8601SystemCompactOffsetNoMillis(commitDate), "-m", message);
        runOrBomb(gitCmd);
    }

    @TestOnly
    public void checkoutRemoteBranchToLocal() {
        CommandLine gitCmd = gitWd().withArgs("checkout", "-b", localBranch(), remoteBranch());
        runOrBomb(gitCmd);
    }

    public void fetch(ConsoleOutputStreamConsumer outputStreamConsumer) {
        log(outputStreamConsumer, "Fetching changes");
        CommandLine gitFetch = gitWd().withArgs("fetch", "origin", "--prune", "--recurse-submodules=no");

        int result = run(gitFetch, outputStreamConsumer);
        if (result != 0) {
            throw new RuntimeException(format("git fetch failed for [%s]", this.workingRepositoryUrl()));
        }
        gc(outputStreamConsumer);
    }

    // Fetch n more commits past the current shallow boundary with "git fetch --deepen=n". Unlike "--depth=n" (which is
    // counted from the branch tip) this never makes the clone shallower. Failure is not fatal; callers are expected to
    // check whether the clone is still missing what they need, and fall back to fully unshallowing.
    public void deepen(ConsoleOutputStreamConsumer outputStreamConsumer, int commits) {
        log(outputStreamConsumer, "Deepening shallow repository by {} commits", commits);
        CommandLine gitFetch = gitWd().withArgs("fetch", "origin", format("--deepen=%d", commits));
        if (run(gitFetch, outputStreamConsumer) != 0) {
            LOG.warn("Deepening shallow repository failed for [{}]", this.workingRepositoryUrl().forDisplay());
        }
    }

    // Unshallow a shallow cloned repository with "git fetch --depth n".
    // Special depth 2147483647 (Integer.MAX_VALUE) are treated as infinite -- fully unshallow
    // https://git-scm.com/docs/git-fetch-pack
    public void unshallow(ConsoleOutputStreamConsumer outputStreamConsumer, Integer depth) {
        log(outputStreamConsumer, "Unshallowing repository with depth {}", depth);
        CommandLine gitFetch = gitWd()
            .withArgs("fetch", "origin")
            .withArg(format("--depth=%d", depth));

        int result = run(gitFetch, outputStreamConsumer);
        if (result != 0) {
            throw new RuntimeException(format("Unshallow repository failed for [%s]", this.workingRepositoryUrl()));
        }
    }

    @TestOnly
    public void init() {
        CommandLine gitCmd = gitWd().withArgs("init");
        runOrBomb(gitCmd);
    }

    @TestOnly
    public List<String> submoduleFolders() {
        CommandLine gitCmd = gitWd().withArgs("submodule", "status");
        ConsoleResult result = runOrBomb(gitCmd);
        return submoduleFolders(result.output());
    }

    @TestOnly
    public void submoduleAdd(String repoUrl, String submoduleNameToPutInGitSubmodules, String folder) {
        List<String> changeSubmoduleNameInGitModules = List.of("config", "--file", ".gitmodules", "--rename-section", "submodule." + folder, "submodule." + submoduleNameToPutInGitSubmodules);
        List<String> addGitModules = List.of("add", ".gitmodules");

        runOrBomb(gitWd().withArgs(gitSubmoduleConfigArgs()).withArgs("submodule", "add", "--", repoUrl, folder));
        runOrBomb(gitWd().withArgs(changeSubmoduleNameInGitModules));
        runOrBomb(gitWd().withArgs(addGitModules));
    }

    @TestOnly
    public void submoduleRemove(String folderName) {
        configRemoveSection("submodule." + folderName);
        CommandLine gitConfig = gitWd().withArgs("config", "-f", ".gitmodules", "--remove-section", "submodule." + folderName);
        runOrBomb(gitConfig);

        CommandLine gitAdd = gitWd().withArgs("add", ".gitmodules");
        runOrBomb(gitAdd);

        CommandLine gitRm = gitWd().withArgs("rm", "--cached", folderName);
        runOrBomb(gitRm);
        FileUtils.deleteQuietly(new File(workingDir, folderName));
    }

    @TestOnly
    public String currentRevision() {
        String[] args = new String[]{"log", "-1", "--pretty=format:%H"};

        CommandLine gitCmd = gitWd().withArgs(args);
        return runOrBomb(gitCmd).outputAsString();
    }

    public String getCurrentBranch() {
        CommandLine getCurrentBranchCommand = gitWd().withArg("rev-parse").withArg("--abbrev-ref").withArg("HEAD");
        ConsoleResult consoleResult = runOrBomb(getCurrentBranchCommand);
        return consoleResult.outputAsString();
    }

    @TestOnly
    public void changeSubmoduleUrl(String submoduleName, String newUrl) {
        String[] args = new String[]{"config", "--file", ".gitmodules", "submodule." + submoduleName + ".url", newUrl};
        CommandLine gitConfig = gitWd().withArgs(args);
        runOrBomb(gitConfig);
    }

    public void submoduleSync() {
        runOrBomb(gitWd().withArgs("submodule", "sync", "--recursive"));
    }

    public boolean isShallow() {
        return new File(workingDir, ".git/shallow").exists();
    }

    public boolean containsRevisionInBranch(Revision revision) {
        String[] args = {"branch", "-r", "--contains", revision.getRevision()};
        CommandLine gitCommand = gitWd().withArgs(args);
        try {
            ConsoleResult consoleResult = runOrBomb(gitCommand);
            return consoleResult.outputAsString().contains(remoteBranch());
        } catch (CommandLineException e) {
            return false;
        }
    }

    protected Map<String, String> submoduleUrls() {
        String[] args = new String[]{"config", "--get-regexp", "^submodule\\..+\\.url"};

        CommandLine gitCmd = gitWd().withArgs(args);
        ConsoleResult result = runOrBomb(gitCmd, false);
        List<String> submoduleList = result.output();
        Map<String, String> submoduleUrls = new HashMap<>();
        for (String submoduleLine : submoduleList) {
            Matcher m = GIT_SUBMODULE_URL_PATTERN.matcher(submoduleLine);
            if (!m.find()) {
                bomb("""
                    Unable to parse git-config output line: %s
                    From output:
                    %s"""
                    .formatted(
                        result.redactFrom(submoduleLine),
                        result.redactFrom(join("\n", submoduleList))
                    )
                );
            }
            submoduleUrls.put(m.group(1), m.group(2));
        }
        return submoduleUrls;
    }

    private CommandLine cloneCommand() {
        return git().withArg("clone");
    }

    private List<Modification> gitLog(String... args) {
        // Git log will only show changes before the currently checked out revision
        InMemoryStreamConsumer outputStreamConsumer = inMemoryConsumer();

        try {
            if (!isSubmodule) {
                fetch(outputStreamConsumer);
            }
        } catch (Exception e) {
            throw new RuntimeException(format("Working directory: %s\n%s", workingDir, outputStreamConsumer.getStdError()), e);
        }

        CommandLine gitCmd = gitWd().withArg("log").withArgs(args);
        ConsoleResult result = runOrBomb(gitCmd);

        GitModificationParser parser = new GitModificationParser();
        List<Modification> mods = parser.parse(result.output());
        for (Modification mod : mods) {
            addModifiedFiles(mod);
        }
        return mods;
    }

    private void addModifiedFiles(Modification mod) {
        ConsoleResult consoleResult = diffTree(mod.getRevision());
        List<String> result = consoleResult.output();

        for (String resultLine : result) {
            // First line is the node
            if (resultLine.equals(mod.getRevision())) {
                continue;
            }

            Matcher m = matchResultLine(resultLine);
            if (!m.find()) {
                bomb("""
                    Unable to parse git-diff-tree output line: %s
                    From output:
                    %s"""
                    .formatted(
                        consoleResult.redactFrom(resultLine),
                        consoleResult.outputForDisplayAsString()
                    )
                );
            }
            mod.createModifiedFile(m.group(2), null, parseGitAction(m.group(1).charAt(0)));
        }
    }

    private ConsoleResult diffTree(String node) {
        CommandLine gitCmd = gitWd().withArgs("diff-tree", "--name-status", "--root", "-r", node);
        return runOrBomb(gitCmd);
    }

    private Matcher matchResultLine(String resultLine) {
        return GIT_DIFF_TREE_PATTERN.matcher(resultLine);
    }

    // Done in a single "git submodule foreach" since each invocation is relatively slow, especially with many submodules
    private void resetModifiedAndUnversionedFilesInSubmodules(ConsoleOutputStreamConsumer outputStreamConsumer) {
        log(outputStreamConsumer, "Removing modified and unversioned files in sub-modules");
        runOrBomb(gitWd().withArgs(submoduleForEachRecursive(false, "git checkout . && git clean " + gitCleanArgs())));
    }

    private String gitCleanArgs() {
        if ("Y".equalsIgnoreCase(System.getProperty(GIT_CLEAN_KEEP_IGNORED_FILES_FLAG))) {
            LOG.info("{} = Y. Using old behaviour for clean using `-dff`", GIT_CLEAN_KEEP_IGNORED_FILES_FLAG);
            return "-dff";
        } else {
            return "-dffx";
        }
    }

    private List<String> gitSubmoduleConfigArgs() {
        if ("Y".equalsIgnoreCase(System.getProperty(GIT_SUBMODULE_ALLOW_FILE_PROTOCOL))) {
            return List.of("-c", "protocol.file.allow=always");
        } else {
            return Collections.emptyList();
        }
    }

    private CommandLine git() {
        CommandLine git = CommandLine.createCommandLine("git").withEncoding(UTF_8);
        return git.withNonArgSecrets(secrets);
    }

    /**
     * Creates git command that includes {@code -C workingDir}. This differs from {@link #gitWd()}
     * in that it does not assert/validate the directory's existence on construction.
     *
     * @return a {@code git} {@link CommandLine} that will switch to {@code workingDir}
     */
    private CommandLine git_C() {
        return git().withArgs("-C", workingDir.getAbsolutePath());
    }

    /**
     * Sets (and verifies existence of) CWD for a git command
     *
     * @return a {@code git} {@link CommandLine} with CWD set to {@code workingDir}.
     */
    private CommandLine gitWd() {
        return git().withWorkingDir(workingDir);
    }

    private void updateSubmodule() {
        CommandLine updateCmd = gitWd().withArgs(gitSubmoduleConfigArgs()).withArgs("submodule", "update");
        runOrBomb(updateCmd);
    }

    private void tryToShallowUpdateSubmodules() {
        if (updateSubmoduleWithDepth(1)) {
            return;
        }
        LOG.warn("git submodule update with --depth=1 failed. Attempting again with --depth={}", UNSHALLOW_TRYOUT_STEP);
        if (updateSubmoduleWithDepth(UNSHALLOW_TRYOUT_STEP)) {
            return;
        }
        LOG.warn("git submodule update with depth={} failed. Attempting again with --depth=Integer.MAX", UNSHALLOW_TRYOUT_STEP);
        if (!updateSubmoduleWithDepth(Integer.MAX_VALUE)) {
            bomb("Failed to update submodule");
        }
    }

    private boolean updateSubmoduleWithDepth(int depth) {
        try {
            runOrBomb(gitWd().withArgs(gitSubmoduleConfigArgs()).withArgs("submodule", "update", "--depth=" + depth));
        } catch (Exception e) {
            LOG.warn(e.getMessage(), e);
            return false;
        }
        return true;
    }

    // Prints the revision checked out in each submodule within the same "git submodule foreach", since each
    // invocation of "git submodule" (including "status") is relatively slow
    private void cleanSubmoduleUnversionedFiles(ConsoleOutputStreamConsumer outputStreamConsumer) {
        log(outputStreamConsumer, "Cleaning unversioned files in sub-modules");
        // "set -f" and an empty IFS disable globbing and field splitting, so the expansions needn't be double-quoted
        List<String> submoduleStatus = runOrBomb(gitWd().withArgs(submoduleForEachRecursive(true,
            "set -f; IFS=; git clean -q " + gitCleanArgs() + " && printf ' %s %s\\n' $(git rev-parse HEAD) $displaypath"
        ))).output();
        if (!submoduleStatus.isEmpty()) {
            log(outputStreamConsumer, "Git sub-module status");
            submoduleStatus.forEach(outputStreamConsumer::stdOutput);
        }
    }

    private void cleanUnversionedFiles(ConsoleOutputStreamConsumer outputStreamConsumer) {
        log(outputStreamConsumer, "Cleaning unversioned files in working copy");
        runOrBomb(gitWd().withArgs("clean", gitCleanArgs()));
    }

    private void removeSubmoduleSectionsFromGitConfig(ConsoleOutputStreamConsumer outputStreamConsumer) {
        log(outputStreamConsumer, "Cleaning submodule configurations in .git/config");
        for (String submoduleFolder : submoduleUrls().keySet()) {
            configRemoveSection("submodule." + submoduleFolder);
        }
    }

    private void configRemoveSection(String section) {
        String[] args = new String[]{"config", "--remove-section", section};
        CommandLine gitCmd = gitWd().withArgs(args);
        runOrBomb(gitCmd, false);
    }

    /**
     * @return whether the checked-out revision declares any submodules, i.e. whether they need to be initialised/updated
     */
    private boolean declaresSubmodules() {
        return new File(workingDir, ".gitmodules").exists();
    }

    /**
     * A cheap check for whether the working copy may contain submodule state needing to be reset or cleaned: submodules
     * declared at the checked-out revision, or any cloned at some earlier revision. This avoids running
     * {@code git submodule} commands, which are relatively slow to invoke, when there is nothing for them to do.
     */
    private boolean mayHaveSubmoduleState() {
        return declaresSubmodules() || new File(workingDir, ".git/modules").isDirectory();
    }

    private void gc(ConsoleOutputStreamConsumer outputStreamConsumer) {
        log(outputStreamConsumer, "Performing git gc");
        CommandLine gitGc = gitWd().withArgs("gc", "--auto");
        run(gitGc, outputStreamConsumer);
    }

    @TestOnly
    private List<String> submoduleFolders(List<String> submoduleLines) {
        List<String> submoduleFolders = new ArrayList<>();
        for (String submoduleLine : submoduleLines) {
            Matcher m = GIT_SUBMODULE_STATUS_PATTERN.matcher(submoduleLine);
            if (!m.find()) {
                bomb("""
                    Unable to parse git-submodule output line: %s
                    From output:
                    %s"""
                    .formatted(submoduleLine, join("\n", submoduleLines))
                );
            }
            submoduleFolders.add(m.group(1));
        }
        return submoduleFolders;
    }

    private void log(ConsoleOutputStreamConsumer outputStreamConsumer, String message, Object... args) {
        if (LOG.isDebugEnabled()) {
            LOG.debug(message, args);
        }
        outputStreamConsumer.stdOutput(MessageFormatter.basicArrayFormat("[GIT] " + message, args));
    }

    // Pass the command as a single argument, which "git submodule foreach" has always evaluated via the shell. Passing
    // it as separate arguments breaks commands with options under --recursive on git 2.22.0 (fixed by 2.22.1/2.23.0).
    // The command is run by git with "sh -c". It must not contain double quotes, since on Windows these are not escaped
    // when the arguments are passed to git, which would then split the command at them.
    private static List<String> submoduleForEachRecursive(boolean quiet, String command) {
        if (command.contains("\"")) {
            throw new IllegalArgumentException("git submodule foreach command must not contain double quotes: " + command);
        }
        return quiet
            ? List.of("submodule", "foreach", "--quiet", "--recursive", command)
            : List.of("submodule", "foreach", "--recursive", command);
    }
}
