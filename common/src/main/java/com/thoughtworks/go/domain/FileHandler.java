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
package com.thoughtworks.go.domain;

import com.thoughtworks.go.util.DigestUtils;
import com.thoughtworks.go.util.ExceptionUtils;
import com.thoughtworks.go.util.FileUtil;
import com.thoughtworks.go.util.SystemEnvironment;
import com.thoughtworks.go.work.GoPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.HttpURLConnection;
import java.nio.file.Files;
import java.util.Date;
import java.util.Objects;

import static java.lang.String.format;

public class FileHandler implements FetchHandler {

    private static final Logger LOG = LoggerFactory.getLogger(FileHandler.class);
    private final File artifact;
    private final String srcFile;
    private final ChecksumValidationPublisher checksumValidationPublisher;
    private ArtifactMd5Checksums artifactMd5Checksums;

    public FileHandler(File artifact, String srcFile) {
        this.artifact = artifact;
        this.srcFile = srcFile;
        checksumValidationPublisher = new ChecksumValidationPublisher();
    }

    @Override
    public String url(String uriPathFromContext) {
        boolean fileExist = artifact.exists();
        if (LOG.isDebugEnabled()) {
            LOG.debug("Requesting the file [{}], exist? [{}]", artifact.getAbsolutePath(), fileExist);
        }
        if (fileExist && artifact.isFile()) {
            try {
                return format("%s/remoting/files/%s?sha1=%s", SystemEnvironment.getNormalizedServiceUrl(), uriPathFromContext, DigestUtils.sha1Base64Url(artifact));
            } catch (IOException e) {
                throw ExceptionUtils.bomb(e);
            }
        } else {
            return format("%s/remoting/files/%s", SystemEnvironment.getNormalizedServiceUrl(), uriPathFromContext);
        }
    }

    @Override
    public void handle(InputStream inputStream) throws IOException {
        String artifactMD5;
        FileUtil.mkdirsParentQuietly(artifact);
        try (inputStream; OutputStream fileOutputStream = Files.newOutputStream(artifact.toPath())) {
            LOG.info("[Artifact File Download] [{}] Download of artifact {} started", new Date(), artifact.getName());
            artifactMD5 = DigestUtils.md5HexWhileCopying(inputStream, fileOutputStream);
            LOG.info("[Artifact File Download] [{}] Download of artifact {} ended", new Date(), artifact.getName());
        }

        new ChecksumValidator(artifactMd5Checksums).validate(srcFile, artifactMD5, checksumValidationPublisher);
    }

    @Override
    public boolean handleResult(int httpCode, GoPublisher goPublisher) {
        checksumValidationPublisher.publish(httpCode, artifact, goPublisher);

        return httpCode < HttpURLConnection.HTTP_BAD_REQUEST;
    }

    @Override
    public void useArtifactMd5Checksums(ArtifactMd5Checksums artifactMd5Checksums) {
        this.artifactMd5Checksums = artifactMd5Checksums;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof FileHandler that &&
            Objects.equals(artifact, that.artifact);
    }

    @Override
    public int hashCode() {
        return artifact != null ? artifact.hashCode() : 0;
    }
}
