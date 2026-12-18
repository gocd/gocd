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
package com.thoughtworks.go.server;

import com.thoughtworks.go.util.SystemEnvironment;
import org.eclipse.jetty.ee8.nested.Request;
import org.eclipse.jetty.ee8.nested.HandlerWrapper;
import org.eclipse.jetty.ee8.nested.ContextHandler;
import org.eclipse.jetty.ee8.nested.ResourceHandler;
import org.eclipse.jetty.util.resource.Resource;
import org.eclipse.jetty.ee8.webapp.WebAppContext;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

public class AssetsContextHandler extends ContextHandler {
    private final AssetsHandler assetsHandler = new AssetsHandler();
    private final SystemEnvironment systemEnvironment;

    public AssetsContextHandler(SystemEnvironment systemEnvironment) {
        super(SystemEnvironment.WEBAPP_CONTEXT_PATH + "/assets");
        this.systemEnvironment = systemEnvironment;

        insertHandler(JettyServer.compressionHandler());
        setHandler(this.assetsHandler);
    }

    public void init(WebAppContext webAppContext) throws IOException {
        String railsRootDirName = webAppContext.getInitParameter("rails.root").replace("/WEB-INF/", "");
        assetsHandler.setAssetsDir(webAppContext.getWebInf().resolve(railsRootDirName + "/public/assets/"));
    }

    AssetsHandler getAssetsHandler() {
        return assetsHandler;
    }

    class AssetsHandler extends HandlerWrapper {
        private final ResourceHandler resourceHandler = new ResourceHandler();

        private AssetsHandler() {
            resourceHandler.setCacheControl("max-age=31536000,public");
            resourceHandler.setEtags(false);

            resourceHandler.setDirAllowed(false);
            resourceHandler.setDirectoriesListed(false);
            setHandler(resourceHandler);
        }

        @Override
        public void handle(String target, Request baseRequest, HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
            if (!systemEnvironment.isDevMode()) {
                super.handle(target, baseRequest, request, response);
            }
        }

        private void setAssetsDir(Resource assetsDir) {
            resourceHandler.setBaseResource(assetsDir);
        }

        public ResourceHandler getResourceHandler() {
            return resourceHandler;
        }
    }

}
