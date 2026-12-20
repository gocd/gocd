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
package com.thoughtworks.go.helper;

import com.thoughtworks.go.config.materials.git.GitMaterial;
import com.thoughtworks.go.config.materials.git.GitMaterialConfig;
import com.thoughtworks.go.domain.materials.Modification;
import com.thoughtworks.go.domain.materials.TestSubprocessExecutionContext;
import com.thoughtworks.go.domain.materials.git.GitCommand;
import com.thoughtworks.go.util.NamedProcessTag;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static com.thoughtworks.go.util.command.CommandLine.createCommandLine;
import static java.nio.charset.StandardCharsets.UTF_8;

public class GitRepoContainingSubmodule extends TestRepo {
    public static final String NAME = "repo-containing-submodule";
    private static final Map<String, File> TEMPLATE_REPOS = new ConcurrentHashMap<>();
    private final File workingDir;
    private File remoteRepoDir;
    private final Map<String, String> submoduleFoldersByName = new HashMap<>();
    private final Map<String, File> submoduleReposByFolder = new HashMap<>();

    public GitRepoContainingSubmodule(Path tempDir) throws Exception {
        super(tempDir);
        this.workingDir = createRandomTempDirectory().toFile();
        remoteRepoDir = createRepo(NAME);
    }

    public File addSubmodule(String repoName, String folderName) throws Exception {
        return addSubmodule(repoName, folderName, folderName);
    }

    /**
     * Submodules are registered directly in .gitmodules and the index, rather than via "git submodule add", which is
     * slow (especially on Windows) and clones each submodule into the remote repository, which nothing needs.
     */
    public File addSubmodule(String repoName, String submoduleNameToPutInGitSubmodules, String folderName) throws Exception {
        File submodule = createRepo(repoName);
        runGit(remoteRepoDir, "config", "--file", ".gitmodules", "submodule." + submoduleNameToPutInGitSubmodules + ".path", folderName);
        runGit(remoteRepoDir, "config", "--file", ".gitmodules", "submodule." + submoduleNameToPutInGitSubmodules + ".url", TestRepo.toFileURI(submodule.getAbsolutePath()));
        runGit(remoteRepoDir, "add", ".gitmodules");
        updateSubmoduleRevision(folderName, git(submodule).currentRevision());
        git(remoteRepoDir).commit("Added submodule " + folderName);
        submoduleFoldersByName.put(submoduleNameToPutInGitSubmodules, folderName);
        submoduleReposByFolder.put(folderName, submodule);
        return submodule;
    }

    public void removeSubmodule(String folderName) {
        runGit(remoteRepoDir, "config", "--file", ".gitmodules", "--remove-section", "submodule." + folderName);
        runGit(remoteRepoDir, "add", ".gitmodules");
        runGit(remoteRepoDir, "rm", "--cached", "--quiet", folderName);
        git(remoteRepoDir).commit("Removed submodule " + folderName);
    }

    private void updateSubmoduleRevision(String folderName, String revision) {
        runGit(remoteRepoDir, "update-index", "--add", "--cacheinfo", "160000," + revision + "," + folderName);
    }

    private static String runGit(File workingDir, String... args) {
        return createCommandLine("git").withEncoding(UTF_8).withWorkingDir(workingDir).withArgs(args)
            .runOrBomb(true, new NamedProcessTag("git")).outputAsString();
    }

    public String currentRevision(String repoFolder) {
        return git(workingCopy(repoFolder)).currentRevision();
    }

    /**
     * @return the files committed to the given repository by this fixture, excluding e.g. {@code .git}
     */
    public List<File> files(String repoFolder) {
        return Arrays.stream(workingCopy(repoFolder).listFiles((dir, name) -> name.startsWith("file-"))).sorted().toList();
    }

    public GitMaterial mainRepo() {
        return material();
    }

    @Override
    public String projectRepositoryUrl() {
        return TestRepo.toFileURI(remoteRepoDir.getAbsoluteFile());
    }

    @Override
    public List<Modification> checkInOneFile(String fileName, String comment) throws Exception {
        addAndCommitNewFile(remoteRepoDir, fileName, comment);
        return latestModification();
    }

    public List<Modification> modifyOneFileInSubmoduleAndUpdateMainRepo(File remoteSubmoduleRepoLocation,
                                                                        String submoduleNameInRepo, String fileName,
                                                                        String newContentOfFile) throws Exception {
        String comment = "Changed file: " + fileName + " in submodule: " + remoteSubmoduleRepoLocation;
        changeFile(remoteSubmoduleRepoLocation, fileName, newContentOfFile);
        checkInOneFile(remoteSubmoduleRepoLocation, new File(fileName), comment);

        updateSubmoduleRevision(submoduleNameInRepo, git(remoteSubmoduleRepoLocation).currentRevision());
        git(remoteRepoDir).commit(comment);

        return latestModification();
    }

    public void goBackOneCommitInSubmoduleAndUpdateMainRepo(String submoduleNameInRepo) {
        String previousRevision = runGit(submoduleReposByFolder.get(submoduleNameInRepo), "rev-parse", "HEAD~1");
        updateSubmoduleRevision(submoduleNameInRepo, previousRevision);
        git(remoteRepoDir).commit("Went to previous commit in submodule");
    }

    @Override
    public List<Modification> latestModification() {
        File dir = workingCopy("local-working-copy");
        return mainRepo().latestModification(dir, new TestSubprocessExecutionContext());
    }

    @Override
    public GitMaterial material() {
        return new GitMaterial(remoteRepoDir.getAbsolutePath());
    }

    public void changeSubmoduleUrl(String submoduleName) throws Exception {
        File newSubmodule = createRepo("new-submodule");
        addAndCommitNewFile(newSubmodule, "new", "make a commit");

        runGit(remoteRepoDir, "config", "--file", ".gitmodules", "submodule." + submoduleName + ".url", newSubmodule.getAbsolutePath());
        runGit(remoteRepoDir, "add", ".gitmodules");
        updateSubmoduleRevision(submoduleFoldersByName.get(submoduleName), git(newSubmodule).currentRevision());
        git(remoteRepoDir).commit("change submodule url");
    }

    private File workingCopy(String repoFolder) {
        return new File(workingDir, repoFolder);
    }

    private File createRepo(String repoName) throws IOException {
        File repo = new File(workingDir, repoName);
        // Reuse a repository already created by this instance, since copying over it can fail, e.g. as git objects
        // are read-only on Windows
        if (!repo.exists()) {
            FileUtils.copyDirectory(templateRepoFor(repoName), repo);
        }
        return repo;
    }

    /**
     * Creating a repository with some history requires many git processes, which is relatively slow (especially on
     * Windows), whereas the result only differs by name. Create each once per JVM, and copy it for each test.
     */
    private static File templateRepoFor(String repoName) throws IOException {
        try {
            return TEMPLATE_REPOS.computeIfAbsent(repoName, name -> {
                try {
                    Path templateDir = Files.createTempDirectory("gocd-git-submodule-test-repo-template");
                    Runtime.getRuntime().addShutdownHook(new Thread(() -> FileUtils.deleteQuietly(templateDir.toFile())));
                    File templateRepo = new File(templateDir.toFile(), name);
                    initRepoWithHistory(templateRepo, name);
                    return templateRepo;
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private static void initRepoWithHistory(File repo, String repoName) throws IOException {
        Files.createDirectories(repo.toPath());
        git(repo).init();
        createCommandLine("git").withEncoding(UTF_8).withWorkingDir(repo).withArgs("config", "user.name", "go_test").runOrBomb(true, new NamedProcessTag("git_config"));
        createCommandLine("git").withEncoding(UTF_8).withWorkingDir(repo).withArgs("config", "user.email", "go_test@go_test.me").runOrBomb(true, new NamedProcessTag("git_config"));
        createCommandLine("git").withEncoding(UTF_8).withWorkingDir(repo).withArgs("config", "commit.gpgSign", "false").runOrBomb(true, new NamedProcessTag("git_config"));

        for (int i = 1; i <= 2; i++) {
            String fileName = "file-" + repoName + "-" + i;
            addAndCommitNewFile(repo, fileName, "Added " + fileName);
        }
    }

    private static void addAndCommitNewFile(File repoFolder, String fileName, String comments) throws IOException {
        File testFile = new File(repoFolder, fileName);
        testFile.createNewFile();
        checkInOneFile(repoFolder, testFile, comments);
    }

    private static void checkInOneFile(File repoFolder, File testFile, String comments) {
        git(repoFolder).add(testFile);
        git(repoFolder).commit(comments);
    }

    private static GitCommand git(File workingDir) {
        return new GitCommand(null, workingDir, GitMaterialConfig.DEFAULT_BRANCH, false, null);
    }

    private void changeFile(File parentDir, String fileName, String newFileContent) throws IOException {
        File fileToChange = new File(parentDir, fileName);
        Files.writeString(fileToChange.toPath(), newFileContent, UTF_8);
    }
}
