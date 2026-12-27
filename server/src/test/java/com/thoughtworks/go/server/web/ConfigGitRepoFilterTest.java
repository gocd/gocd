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
package com.thoughtworks.go.server.web;

import com.thoughtworks.go.util.JGitTestUtil;
import org.eclipse.jetty.ee8.servlet.FilterHolder;
import org.eclipse.jetty.ee8.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.TransportException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.transport.PacketLineIn;
import org.eclipse.jgit.transport.PacketLineOut;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.servlet.DispatcherType;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.zip.GZIPOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfigGitRepoFilterTest {
    @TempDir
    Path tempDir;

    private Git serverRepo;
    private Server server;
    private String repoUrl;

    @BeforeEach
    void setUp() throws Exception {
        JGitTestUtil.measureFileTimestampResolutionOutside(tempDir.toFile());
        serverRepo = Git.init().setDirectory(tempDir.resolve("server").toFile()).setInitialBranch("master").call();
        commit("cruise-config.xml", "<cruise/>");

        server = new Server(0);
        ServletContextHandler context = new ServletContextHandler();
        context.setContextPath("/go");
        context.addFilter(new FilterHolder(new ConfigGitRepoFilter(serverRepo.getRepository())), ConfigGitRepoFilter.PATH + "/*", EnumSet.of(DispatcherType.REQUEST));
        server.setHandler(context);
        server.start();
        repoUrl = "http://localhost:" + ((ServerConnector) server.getConnectors()[0]).getLocalPort() + "/go" + ConfigGitRepoFilter.PATH;
    }

    @AfterEach
    void tearDown() throws Exception {
        server.stop();
        serverRepo.close();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void shouldCloneAndFetch(int protocolVersion) throws Exception {
        File clientDir = tempDir.resolve("client").toFile();
        try (Git client = Git.init().setDirectory(clientDir).call()) {
            setProtocolVersion(client.getRepository(), protocolVersion);
            client.remoteAdd().setName("origin").setUri(new URIish(repoUrl)).call();

            client.fetch().call();
            client.checkout().setName("master").setCreateBranch(true).setStartPoint("origin/master").call();
            assertThat(Files.readString(clientDir.toPath().resolve("cruise-config.xml"))).isEqualTo("<cruise/>");

            RevCommit next = commit("cruise-config.xml", "<cruise schemaVersion=\"1\"/>");
            client.fetch().call();

            assertThat(client.getRepository().resolve("origin/master")).isEqualTo(next.getId());
        }
    }

    @Test
    void shouldAcceptGzippedUploadPackRequests() throws Exception {
        ObjectId head = serverRepo.getRepository().resolve("HEAD");
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        try (OutputStream gzip = new GZIPOutputStream(request)) {
            PacketLineOut out = new PacketLineOut(gzip);
            out.writeString("want " + head.name() + "\n");
            out.end();
            out.writeString("done\n");
        }

        HttpURLConnection connection = open("/git-upload-pack");
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/x-git-upload-pack-request");
        connection.setRequestProperty("Content-Encoding", "gzip");
        try (OutputStream out = connection.getOutputStream()) {
            request.writeTo(out);
        }

        assertThat(connection.getResponseCode()).isEqualTo(200);
        assertThat(connection.getContentType()).isEqualTo("application/x-git-upload-pack-result");
        try (InputStream in = connection.getInputStream()) {
            assertThat(new PacketLineIn(in).readString()).isEqualTo("NAK");
            assertThat(new String(in.readNBytes(4), UTF_8)).isEqualTo("PACK");
        }
    }

    @Test
    void shouldReportPackProtocolErrorsToGitClients() throws Exception {
        HttpURLConnection connection = open("/git-upload-pack");
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/x-git-upload-pack-request");
        try (OutputStream out = connection.getOutputStream()) {
            PacketLineOut pkt = new PacketLineOut(out);
            pkt.writeString("want " + ObjectId.zeroId().name() + "\n");
            pkt.end();
            pkt.writeString("done\n");
        }

        assertThat(connection.getResponseCode()).isEqualTo(200);
        try (InputStream in = connection.getInputStream()) {
            assertThat(new PacketLineIn(in).readString()).startsWith("ERR ").contains("want " + ObjectId.zeroId().name());
        }
    }

    @Test
    void shouldRejectPushes() throws Exception {
        try (Git client = Git.cloneRepository().setURI(repoUrl).setDirectory(tempDir.resolve("client").toFile()).call()) {
            client.commit().setMessage("change").setAllowEmpty(true).setSign(false).call();

            assertThatThrownBy(() -> client.push().call()).isInstanceOf(TransportException.class);
        }
        assertThat(open("/info/refs?service=git-receive-pack").getResponseCode()).isEqualTo(403);
        assertThat(open("/git-receive-pack").getResponseCode()).isEqualTo(404);
    }

    @Test
    void shouldNotSupportDumbProtocolOrOtherPaths() throws Exception {
        assertThat(open("/info/refs").getResponseCode()).isEqualTo(403);
        assertThat(open("/HEAD").getResponseCode()).isEqualTo(404);
        assertThat(open("/objects/info/packs").getResponseCode()).isEqualTo(404);
        assertThat(open("/git-upload-pack").getResponseCode()).isEqualTo(404);
    }

    @Test
    void shouldRejectUnexpectedUploadPackContentTypes() throws Exception {
        HttpURLConnection connection = open("/git-upload-pack");
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.getOutputStream().close();

        assertThat(connection.getResponseCode()).isEqualTo(415);
    }

    @Test
    void shouldNotCacheRefAdvertisements() throws Exception {
        HttpURLConnection connection = open("/info/refs?service=git-upload-pack");

        assertThat(connection.getResponseCode()).isEqualTo(200);
        assertThat(connection.getContentType()).isEqualTo("application/x-git-upload-pack-advertisement");
        assertThat(connection.getHeaderField("Cache-Control")).isEqualTo("no-cache, max-age=0, must-revalidate");
        try (InputStream in = connection.getInputStream()) {
            assertThat(new PacketLineIn(in).readString()).isEqualTo("# service=git-upload-pack");
        }
    }

    private HttpURLConnection open(String path) throws IOException {
        return (HttpURLConnection) URI.create(repoUrl + path).toURL().openConnection();
    }

    private RevCommit commit(String file, String content) throws Exception {
        Files.writeString(serverRepo.getRepository().getWorkTree().toPath().resolve(file), content);
        serverRepo.add().addFilepattern(file).call();
        return serverRepo.commit().setMessage("update " + file).setAuthor("go", "go@example.com").setCommitter("go", "go@example.com").setSign(false).call();
    }

    private static void setProtocolVersion(Repository repository, int version) throws IOException {
        StoredConfig config = repository.getConfig();
        config.setInt("protocol", null, "version", version);
        config.save();
    }
}
