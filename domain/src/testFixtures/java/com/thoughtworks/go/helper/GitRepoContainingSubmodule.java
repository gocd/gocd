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
import com.thoughtworks.go.domain.materials.mercurial.StringRevision;
import com.thoughtworks.go.util.MaterialFingerprintTag;
import com.thoughtworks.go.util.NamedProcessTag;
import com.thoughtworks.go.util.command.CommandLine;
import org.apache.commons.io.FileUtils;
import org.zeroturnaround.exec.ProcessExecutor;
import org.zeroturnaround.exec.ProcessResult;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;

import static com.thoughtworks.go.util.ExceptionUtils.bomb;
import static com.thoughtworks.go.util.command.CommandLine.createCommandLine;
import static com.thoughtworks.go.util.command.ProcessOutputStreamConsumer.inMemoryConsumer;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

public class GitRepoContainingSubmodule extends TestRepo {
    public static final String NAME = "repo-containing-submodule";
    private static final Map<String, File> TEMPLATE_REPOS = new ConcurrentHashMap<>();
    private final File workingDir;
    private File remoteRepoDir;

    public GitRepoContainingSubmodule(Path tempDir) throws Exception {
        super(tempDir);
        this.workingDir = createRandomTempDirectory().toFile();
        remoteRepoDir = createRepo(NAME);
    }

    public File addSubmodule(String repoName, String folderName) throws Exception {
        return addSubmodule(repoName, folderName, folderName);
    }

    public File addSubmodule(String repoName, String submoduleNameToPutInGitSubmodules, String folderName) throws Exception {
        File submodule = createRepo(repoName);
        git(remoteRepoDir).submoduleAdd(TestRepo.toFileURI(submodule.getAbsolutePath()), submoduleNameToPutInGitSubmodules, folderName);
        git(remoteRepoDir).commit("Added submodule " + folderName);
        return submodule;
    }

    public void removeSubmodule(String folderName) {
        git(remoteRepoDir).updateSubmoduleWithInit(inMemoryConsumer(), false);
        git(remoteRepoDir).submoduleRemove(folderName);
        git(remoteRepoDir).commit("Removed submodule " + folderName);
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

        CommandLine.createCommandLine("git")
            .withEncoding(UTF_8)
            .withArg("pull")
            .withWorkingDir(new File(remoteRepoDir, submoduleNameInRepo))
            .runOrBomb(new MaterialFingerprintTag(null));
        checkInOneFile(remoteRepoDir, new File(submoduleNameInRepo), comment);

        return latestModification();
    }

    public void goBackOneCommitInSubmoduleAndUpdateMainRepo(String submoduleNameInRepo) {
        File submoduleDir = new File(remoteRepoDir, submoduleNameInRepo);
        exec(submoduleDir, "git", "reset", "HEAD~1");
        exec(submoduleDir, "git", "clean", "-dffx");
        exec(remoteRepoDir, "git", "add", ".");
        git(remoteRepoDir).commit("Went to previous commit in submodule");
    }

    private void exec(File workingDir, String... command) {
        try {
            ProcessResult result = new ProcessExecutor().directory(workingDir).command(command).readOutput(true).execute();

            assertThat(result.getExitValue())
                .as("output:\n%s", result.outputUTF8())
                .isZero();
        } catch (IOException | InterruptedException | TimeoutException e) {
            bomb(e);
        }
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

        git(remoteRepoDir).changeSubmoduleUrl(submoduleName, newSubmodule.getAbsolutePath());
        git(remoteRepoDir).submoduleSync();

        git(new File(remoteRepoDir, "local-submodule")).fetch(inMemoryConsumer());
        git(new File(remoteRepoDir, "local-submodule")).resetHard(inMemoryConsumer(), new StringRevision("origin/master"));
        git(remoteRepoDir).add(new File(".gitmodules"));
        git(remoteRepoDir).add(new File("local-submodule"));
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
