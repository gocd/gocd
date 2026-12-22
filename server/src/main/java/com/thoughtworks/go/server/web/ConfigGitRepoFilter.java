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

import com.thoughtworks.go.config.ConfigRepository;
import org.eclipse.jgit.errors.PackProtocolException;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.PacketLineOut;
import org.eclipse.jgit.transport.RefAdvertiser.PacketLineOutRefAdvertiser;
import org.eclipse.jgit.transport.ServiceMayNotContinueException;
import org.eclipse.jgit.transport.UploadPack;
import org.eclipse.jgit.transport.UploadPackInternalServerErrorException;
import org.jetbrains.annotations.VisibleForTesting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.context.ContextLoader;

import javax.servlet.*;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;

import static javax.servlet.http.HttpServletResponse.*;

/**
 * Read-only Git smart HTTP (v0 and v2) for the config repository; a minimal replacement for JGit's jakarta-based GitFilter.
 */
public class ConfigGitRepoFilter implements Filter {
    private static final Logger LOG = LoggerFactory.getLogger(ConfigGitRepoFilter.class);

    static final String PATH = "/api/config-repository.git";
    private static final String UPLOAD_PACK = "git-upload-pack";
    private static final String UPLOAD_PACK_REQUEST_TYPE = "application/x-git-upload-pack-request";
    private static final String UPLOAD_PACK_RESULT_TYPE = "application/x-git-upload-pack-result";
    private static final String UPLOAD_PACK_ADVERTISEMENT_TYPE = "application/x-git-upload-pack-advertisement";

    private Repository repository;

    @SuppressWarnings("unused")
    public ConfigGitRepoFilter() {
    }

    @VisibleForTesting
    ConfigGitRepoFilter(Repository repository) {
        this.repository = repository;
    }

    @Override
    public void init(FilterConfig config) {
        if (repository == null) {
            repository = ContextLoader.getCurrentWebApplicationContext().getBean(ConfigRepository.class).getGitRepo();
        }
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse res = (HttpServletResponse) response;
        String path = req.getRequestURI().substring(req.getContextPath().length());

        if (path.equals(PATH + "/info/refs") && "GET".equals(req.getMethod())) {
            if (UPLOAD_PACK.equals(req.getParameter("service"))) {
                advertiseRefs(req, res);
            } else {
                res.sendError(SC_FORBIDDEN, "Only Git's smart HTTP protocol is supported");
            }
        } else if (path.equals(PATH + "/" + UPLOAD_PACK) && "POST".equals(req.getMethod())) {
            uploadPack(req, res);
        } else {
            res.sendError(SC_NOT_FOUND);
        }
    }

    private void advertiseRefs(HttpServletRequest req, HttpServletResponse res) throws IOException {
        res.setHeader("Expires", "Fri, 01 Jan 1980 00:00:00 GMT");
        res.setHeader("Pragma", "no-cache");
        res.setHeader("Cache-Control", "no-cache, max-age=0, must-revalidate");
        res.setContentType(UPLOAD_PACK_ADVERTISEMENT_TYPE);

        try (UploadPack up = newUploadPack(req)) {
            up.sendAdvertisedRefs(new PacketLineOutRefAdvertiser(new PacketLineOut(res.getOutputStream())), UPLOAD_PACK);
        } catch (ServiceMayNotContinueException e) {
            if (!e.isOutput()) {
                sendGitError(res, UPLOAD_PACK_ADVERTISEMENT_TYPE, e.getStatusCode(), e.getMessage(), true);
            }
        }
    }

    private void uploadPack(HttpServletRequest req, HttpServletResponse res) throws IOException {
        if (!UPLOAD_PACK_REQUEST_TYPE.equals(req.getContentType())) {
            res.sendError(SC_UNSUPPORTED_MEDIA_TYPE);
            return;
        }
        String encoding = req.getHeader("Content-Encoding");
        if (encoding != null && !encoding.equals("gzip") && !encoding.equals("x-gzip")) {
            res.sendError(SC_UNSUPPORTED_MEDIA_TYPE, "Unsupported Content-Encoding: " + encoding);
            return;
        }

        res.setContentType(UPLOAD_PACK_RESULT_TYPE);
        try (UploadPack up = newUploadPack(req);
             InputStream in = encoding == null ? req.getInputStream() : new GZIPInputStream(req.getInputStream())) {
            up.uploadWithExceptionPropagation(in, res.getOutputStream(), null);
        } catch (UploadPackInternalServerErrorException e) {
            LOG.error("Internal error serving config repository to Git client", e.getCause());
        } catch (ServiceMayNotContinueException e) {
            if (!e.isOutput()) {
                sendGitError(res, UPLOAD_PACK_RESULT_TYPE, e.getStatusCode(), e.getMessage(), false);
            }
        } catch (PackProtocolException e) {
            sendGitError(res, UPLOAD_PACK_RESULT_TYPE, SC_OK, e.getMessage(), false);
        } catch (IOException | RuntimeException e) {
            LOG.error("Error serving config repository to Git client", e);
            sendGitError(res, UPLOAD_PACK_RESULT_TYPE, SC_INTERNAL_SERVER_ERROR, "Internal server error", false);
        }
    }

    private UploadPack newUploadPack(HttpServletRequest req) {
        UploadPack up = new UploadPack(repository);
        up.setBiDirectionalPipe(false);
        String protocol = req.getHeader("Git-Protocol");
        if (protocol != null) {
            up.setExtraParameters(Arrays.asList(protocol.split(":")));
        }
        return up;
    }

    private static void sendGitError(HttpServletResponse res, String contentType, int status, String message, boolean advertisement) throws IOException {
        if (res.isCommitted()) {
            return;
        }
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        PacketLineOut out = new PacketLineOut(buf);
        if (advertisement) {
            out.writeString("# service=" + UPLOAD_PACK + "\n");
            out.end();
        }
        out.writeString("ERR " + message);

        res.reset();
        res.setStatus(status);
        res.setContentType(contentType);
        res.setContentLength(buf.size());
        try (OutputStream os = res.getOutputStream()) {
            buf.writeTo(os);
        }
    }

    @Override
    public void destroy() {
    }
}
