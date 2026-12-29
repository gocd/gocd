<#--
 Copyright Thoughtworks, Inc.

 Licensed under the Apache License, Version 2.0 (the "License");
 you may not use this file except in compliance with the License.
 You may obtain a copy of the License at

     http://www.apache.org/licenses/LICENSE-2.0

 Unless required by applicable law or agreed to in writing, software
 distributed under the License is distributed on an "AS IS" BASIS,
 WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 See the License for the specific language governing permissions and
 limitations under the License.
 -->
<#-- @ftlvariable name="customized_name" type="java.lang.String" -->
<#-- @ftlvariable name="customized_path" type="java.lang.String" -->
<#assign _customized_name_tab_content = "tab-content-of-" + customized_name?lower_case >
<#assign _customized_path_restful_url = req.getContextPath() + presenter.restfulArtifactUrlSafe(customized_path) >
<div id="${_customized_name_tab_content}" style='display:none'>
</div>
<script>
window["${_customized_name_tab_content}_callback"] = function() {
    const contentElement = $("#${_customized_name_tab_content}");
    if ((contentElement.html() || "").includes("iframe")) {
        return;
    }
    const iframe = '<iframe name="isolated-artifact-tab" src="${_customized_path_restful_url}" frameborder="0"></iframe>';
    contentElement.html('<div><a href="${_customized_path_restful_url}">Download ${customized_name}</a></div>' + iframe);
    contentElement.show();

    // Isolated artifacts send their height, see artifacts/isolated_html_artifact_shim.js. They are not trusted, so limit what they can ask for.
    const iframeElement = contentElement.find("iframe");
    window.addEventListener("message", function(event) {
        const isFromIsolatedArtifact = event.source === iframeElement[0].contentWindow && event.origin === "null"; // sandboxed
        if (isFromIsolatedArtifact && iframeElement.is(":visible") && Number.isFinite(event.data?.isolatedPageHeight)) {
            iframeElement.height(Math.min(event.data.isolatedPageHeight, 100000));
        }
    });
}
</script>
