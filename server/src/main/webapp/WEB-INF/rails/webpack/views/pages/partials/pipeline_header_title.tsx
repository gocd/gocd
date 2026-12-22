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

import {MithrilViewComponent} from "jsx/mithril-component";
import m from "mithril";
import {EntityHeaderTitle} from "views/pages/partials/entity_header_title";

interface Attrs {
  pipelineName: string;
  // When provided, the pipeline name is rendered as a link to this href.
  link?: string;
  linkTitle?: string;
}

export class PipelineHeaderTitle extends MithrilViewComponent<Attrs> {
  view(vnode: m.Vnode<Attrs>): m.Children {
    const {pipelineName, link, linkTitle} = vnode.attrs;
    return <EntityHeaderTitle label="Pipeline" name={pipelineName} link={link} linkTitle={linkTitle}/>;
  }
}
