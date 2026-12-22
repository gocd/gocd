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
Graph_Renderer = function (container) {
  'use strict';
  var jContainer = $(container);
  var width = 200; // Default width of a node
  var height = 110; // Default height of a node
  var current, current_material;
  var isCurrent;
  var levels;
  var pipeline_gui;
  var nodeClassName = '';
  var maxWidth = 100; //width of svg container
  var maxHeight = 100; //height of svg container
  var svg;
  var noInstanceMessage = "No instance of this pipeline has run for any of the direct upstream dependency revision.";
  var analyticsModeEnabled = false;
  var selectPipelineCallback;
  var selectMaterialCallback;

  Graph_Renderer.prototype.invoke = function (vsm) {
    current = vsm.current_pipeline;
    current_material = vsm.current_material;
    levels = vsm.levels;

    if (current != null && current != undefined) {
      jContainer.append('<div class="highlight"></div>');
    }

    renderEntities(levels);
    materialBoxCreation();
    resetContainerPosition();
    if (d3) {
      renderConnections(levels);
    }

    initMiniMap();
    addBehaviors();
  };

  var highlightCurrentNode = function highlightCurrentNode() {
    $(".current").addClass("vsm-current-node");
  };

  var removeNodeSelection = function removeNodeSelection() {
    $(".current").removeClass("vsm-current-node");
    $(".other-node").removeClass("vsm-other-node");
  };

  var hoverOnMaterial = function () {
    var isSelected = $(this).hasClass("vsm-other-node") || $(this).hasClass("vsm-current-node");
    !isSelected && $(this).find('.onhover-material-overlay').removeClass("hidden");
  };

  var hoverOutMaterial = function () {
    $(this).find('.onhover-material-overlay').addClass("hidden");
  };

  var hoverOnPipeline = function () {
    var isSelected = $(this).hasClass("vsm-other-node");
    !isSelected && $(this).find('.onhover-pipeline-overlay').removeClass("hidden");
  };

  var hoverOutPipeline = function () {
    $(this).find('.onhover-pipeline-overlay').addClass("hidden");
  };

  var addPipelineOnHoverSelectStyles = function () {
    $("<div class=\"onhover-pipeline-overlay hidden\">" +
      "   <div class=\"plus-symbol\">+</div><div class=\"click-text\">select pipeline</div>" +
      "</div>").appendTo('.vsm-entity.pipeline');

    $(".vsm-entity.pipeline.other-node").on('mouseover', hoverOnPipeline).on('mouseout', hoverOutPipeline);
  };

  var addMaterialOnHoverSelectStyles = function () {
    $("<div class=\"onhover-material-overlay hidden\">" +
      "    <div class=\"plus-symbol\">+</div><div class=\"click-text\">select material</div>" +
      "</div>").appendTo('.vsm-entity.material');

    $(".vsm-entity.material.other-node").on('mouseover', hoverOnMaterial).on('mouseout', hoverOutMaterial);
  };

  var removePipelineOnHoverStyles = function () {
    $(".onhover-pipeline-overlay").remove();
    $(".vsm-entity.pipeline.other-node").off('mouseover', hoverOnPipeline).off('mouseout', hoverOutPipeline);
  };

  var removeMaterialOnHoverStyles = function () {
    $(".onhover-material-overlay").remove();
    $(".vsm-entity.material.other-node").off('mouseover', hoverOnMaterial).off('mouseout', hoverOutMaterial);
  };

  function hideMultiplePipelineInstances() {
    $('.vsm-entity.pipeline .show-more').addClass("hidden");

    $('.vsm-entity.pipeline .instances').get().forEach(function (instances) {
      const jInstances = $(instances);
      if (jInstances.children().length > 1) {
        jInstances.children().get().forEach(function (instance, index) {
          if (index !== 0) {
            $(instance).addClass("hidden");
          }
        });
      }
    });
  }

  Graph_Renderer.prototype.enableAnalyticsMode = function () {
    if (analyticsModeEnabled) {
      return;
    }
    analyticsModeEnabled = true;
    const container = $('#vsm-container');
    container.height(container.height() - 92);

    const pipelines = $('.vsm-entity.pipeline');
    $('.vsm-entity.pipeline a').css({"pointer-events": "none"});
    $('.vsm-entity.material').on("click", selectMaterial);
    pipelines.on("click", selectPipeline);
    pipelines.addClass("vsm-pipeline-node");
    pipelines.removeClass("expanded");
    $('.vsm-entity.pipeline h3 a').addClass("vsm-pipeline-unclickable-name");
    $('.vsm-entity.pipeline .pipeline_actions').addClass("hidden");
    $('.vsm-entity.pipeline .instances .instance .vsm_link_wrapper').addClass("hidden");
    $('.vsm-entity.pipeline .instances .instance .duration').addClass("hidden");
    hideMultiplePipelineInstances();

    addPipelineOnHoverSelectStyles();
    addMaterialOnHoverSelectStyles();

    highlightCurrentNode();
  };

  Graph_Renderer.prototype.disableAnalyticsMode = function () {
    analyticsModeEnabled = false;
    $('.vsm-entity a').css({"pointer-events": "auto"});
    const container = $('#vsm-container');
    container.height(container.height() + 92);

    const materials = $('.vsm-entity.material');
    const pipelines = $('.vsm-entity.pipeline');
    materials.css({"pointer-events": "auto"});
    materials.off('click', selectMaterial);
    pipelines.off('click', selectPipeline);
    pipelines.removeClass("vsm-pipeline-node");

    $('div.show-more:contains("less...")').parent().addClass('expanded');
    $('.vsm-entity.pipeline h3 a').removeClass("vsm-pipeline-unclickable-name");
    $('.vsm-entity.pipeline .pipeline_actions').removeClass("hidden");
    $('.vsm-entity.pipeline .instances .instance .vsm_link_wrapper').removeClass("hidden");
    $('.vsm-entity.pipeline .instances .instance .duration').removeClass("hidden");
    $('.vsm-entity.pipeline .instances .instance').removeClass("hidden");
    $('.vsm-entity.pipeline .show-more').removeClass("hidden");

    removePipelineOnHoverStyles();
    removeMaterialOnHoverStyles();

    removeNodeSelection();
  };

  Graph_Renderer.prototype.resetAnalyticsMode = function () {
    $(".other-node").removeClass("vsm-other-node");
  };

  Graph_Renderer.prototype.registerSelectPipelineCallback = function (callback) {
    selectPipelineCallback = callback;
  };

  Graph_Renderer.prototype.registerSelectMaterialCallback = function (callback) {
    selectMaterialCallback = callback;
  };

  var clearCurrentSelection = function clearCurrentSelection() {
    $(".other-node").removeClass("vsm-other-node");
  };

  var selectMaterial = function selectMaterial(e) {
    e.stopPropagation();
    clearCurrentSelection();

    var vsmEntity = $(this).closest('.vsm-entity');
    $(vsmEntity).addClass("vsm-other-node");
    $(vsmEntity).find('.onhover-material-overlay').addClass("hidden");
    selectMaterialCallback(vsmEntity.data("material-name"), vsmEntity.data("fingerprint"), vsmEntity.data("level"));
  };

  var selectPipeline = function selectPipeline() {
    clearCurrentSelection();

    var vsmEntity = $(this).closest('.vsm-entity');
    if ($(vsmEntity).hasClass('vsm-current-node')) {
      return;
    }

    $(vsmEntity).addClass("vsm-other-node");
    $(vsmEntity).find('.onhover-pipeline-overlay').addClass("hidden");
    selectPipelineCallback(vsmEntity.data("pipeline-name"), vsmEntity.data("level"));
  };

  function resetContainerPosition() {
    jContainer.scrollTop(0);
    jContainer.scrollLeft(0);
  }

  // Needs to match logic within stage_overview_shim_for_vsm.tsx which makes placement decisions based on nodes
  function sanitizeVsmNodeId(id) {
    // Pipeline names can have periods in them; for unknown reasons historically prior to the OSS epoch
    // these have had periods replaced with '_id-'.
    return id.replace(/\./g, '_id-');
  }

  function renderEntities(levels) {
    $.each(levels, function (i, level) {
      $.each(level.nodes, function (j, node) {
        var depth = node.depth - 1;

        if (node.node_type != 'PIPELINE' && node.node_type != 'DUMMY') {
          node.originalId = node.id;
          node.id = (/\d/.test(node.id.charAt(0))) ? `a${node.id}` : node.id;
        }

        if (node.id != current) {
          if (node.node_type != 'PIPELINE' && node.node_type != 'DUMMY') {
            pipeline_gui = renderMaterialCommits(node);
            var current_material_class = node.originalId === current_material ? 'current' : '';
            var material_conflicts = node.view_type == 'WARNING' ? 'conflicts' : '';
            pipeline_gui += `<div id="${sanitizeVsmNodeId(node.id)}" class="vsm-entity material other-node ${node.node_type.toLowerCase()} ${current_material_class} ${material_conflicts}" style="`;
            pipeline_gui += `top:${((height * depth) + (50 * depth)) + 50}px; left:${((width * i) + (90 * i)) + 100}px"`;
            pipeline_gui += `data-material-name="${_.escape(node.name)}" data-fingerprint="${node.originalId}" data-level=${i}`;
            pipeline_gui += '>';
            pipeline_gui += renderScmEntity(node);

          } else {
            pipeline_gui = `<div id="${sanitizeVsmNodeId(node.id)}" class="vsm-entity other-node ${node.node_type.toLowerCase()}" style="`;
            pipeline_gui += `top:${((height * depth) + (50 * depth)) + 50}px; left:${((width * i) + (90 * i)) + 20}px"`;
            pipeline_gui += `data-pipeline-name="${node.id}" data-level=${i}`;
            pipeline_gui += '>';
          }
          isCurrent = false;
        } else {
          $(jContainer).find('.highlight').css({'left': (((width * i) + (90 * i)))});
          pipeline_gui = `<div id="${sanitizeVsmNodeId(node.id)}" class="vsm-entity ${node.node_type.toLowerCase()} current" style="`;
          pipeline_gui += `top:${((height * depth) + (50 * depth)) + 30}px; left:${(width * i) + (90 * i)}px`;
          pipeline_gui += '">';
          isCurrent = true;
        }

        if (node.node_type == 'PIPELINE') {
          pipeline_gui += renderPipelineEntity(node);
        } else if (node.node_type == 'DUMMY') {
          pipeline_gui += renderDummyEntity(node);
        }
        pipeline_gui += '</div>';
        jContainer.append(pipeline_gui);
        $(jContainer).find('.highlight').show();
      });
    });
  }

  function isNodeTypeScm() {
    return ['git', 'mercurial', 'subversion', 'perforce', 'tfs', 'package'].indexOf(nodeClassName) === -1;
  }

  function renderScmEntity(node) {
    var gui = '';
    var node_name;
    var modification = firstModification(node);

    if (modification) {
      nodeClassName = node.node_type.toLowerCase();
      var pluginClassName = isNodeTypeScm() ? "scm " : "";
      gui += `<div class= "material_revisions ${pluginClassName}${nodeClassName}"></div>`;
      if (node.node_type === 'PACKAGE' && typeof (node.material_names) !== "undefined") {
        node_name = node.material_names.join();
      } else {
        node_name = node.name;
      }
      gui += `<h3 class="material_type" title="${nodeClassName}: ${_.escape(node_name)}">${_.escape(node_name)}</h3>`;

      if (modification.revision) {
        gui += `<div title="${renderCommentAttribute(modification.comment, node.node_type)}" class= "material_revisions_label">`;
        gui += renderCommentMarkup(modification.comment, node.node_type);
        gui += '</div>';

        gui += '<div class="more">...</div>';
        //rendering dropdown of remaining instances
      }

      gui += '<div class="actions">';
      gui += '<button class="pin" title="Keep dependencies highlighted" />';
      gui += '</div>';

      return gui;
    }
  }

  function firstModification(node) {
    if (node.material_revisions != null && node.material_revisions != undefined && node.material_revisions.length != 0) {
      return node.material_revisions[0].modifications[0];
    }
  }

  function renderMaterialCommits(node) {
    var gui = '';
    var instancesCount;
    var material_name;

    if (node.material_revisions != null && node.material_revisions != undefined && node.material_revisions.length != 0) {
      instancesCount = node.material_revisions.length;
      var list_of_material_name = '';
      if (node.material_names != undefined) {
        for (var i = 0; i < node.material_names.length; i++) {
          material_name = node.material_names[i];
          list_of_material_name += `${_.escape(material_name)}, `;
        }
      }
      gui += `<ul class="instances" data-materialname=${node.id} style="display: none;">`;
      gui += '<li></li>';
      for (let j = 0; j < instancesCount; j++) {
        gui += `<li class="material_revision_header"><div title="${_.escape(node.name)}">${_.escape(node.name)}</div></li>`;
        for (let k = 0; k < node.material_revisions[j].modifications.length; k++) {
          gui += renderScmInstance(node.material_revisions[j].modifications[k], node.node_type);
        }
      }
      gui += '</ul>';
    }
    return gui;
  }

  function materialBoxCreation() {
    var $MaterialRevision = $('.vsm-entity.material');

    $MaterialRevision.on("click", function (event) {
      if (analyticsModeEnabled) {
        return;
      }

      var CommentsBox = $(`ul[data-materialname="${$(this).attr('id')}"]`);
      CommentsBox.slideToggle(100);

      var top = $(this).offset().top + $(this).height() - 3;
      var left = $(this).offset().left + ($(this).outerWidth() / 2) - ($MaterialRevision.outerWidth() / 2) - 20;

      CommentsBox.offset({top, left});

      //keeping last opened box on the top - start
      var index_highest = 0;
      $("ul[data-materialname]").each(function () {
        var index_current = parseInt($(this).css("zIndex"));
        if (index_current > index_highest) {
          index_highest = index_current;
        }
        CommentsBox.css({'z-index': index_highest + 1});
      });
      //keeping last opened box on the top - ends

      event.stopPropagation();
      $(CommentsBox).on("click", function (event) {
        event.stopPropagation();
      });

    });

    $(document).on("click", function () {
      const materialName = $('ul[data-materialname]');
      if (materialName.is(':visible')) {
        materialName.hide();
      }
    });

  }

  function renderScmInstance(instance, node_type) {

    return `<li class="instance">`
      + `<div title="${_.escape(instance.revision)}" class="revision"><span>Revision: </span><a href="${_.escape(instance.locator)}">${_.escape(instance.revision)}</a>` + ` </div>`
      + `<div class="usercomment wraptext">${renderCommentMarkup(instance.comment, node_type)}</div>`
      + `<div class="author">`
      + `<p>${_.escape(instance.user)} </p>`
      + `<p>${_.escape(instance.modified_time)}</p>`
      + `</div>`
      + `</li>`;
  }

  // See webpack/helpers/render_comment.ts (renderCommentToHtml).
  function renderCommentMarkup(comment, node_type) {
    if (node_type !== 'PACKAGE' || _.isEmpty(comment)) {
      return _.escape(comment);
    }

    const comment_map = JSON.parse(comment);
    const package_comment = comment_map['COMMENT'];
    const comment_markup = _.isEmpty(package_comment) ? "" : `${_.escape(package_comment)}<br/>`;

    const trackback_url = comment_map['TRACKBACK_URL'];
    let trackback;
    if (_.isEmpty(trackback_url)) {
      trackback = "Not Provided";
    } else if (/^https?:\/\//i.test(trackback_url)) {
      trackback = `<a href="${_.escape(trackback_url)}" target="trackback">${_.escape(trackback_url)}</a>`;
    } else {
      trackback = _.escape(trackback_url);
    }
    return `${comment_markup}Trackback: ${trackback}`;
  }

  function renderCommentAttribute(comment, node_type) {
    if (node_type !== 'PACKAGE' || _.isEmpty(comment)) {
      return _.escape(comment);
    }

    const comment_map = JSON.parse(comment);
    const package_comment = comment_map['COMMENT'];
    const comment_tooltip = _.isEmpty(package_comment) ? "" : `${_.escape(package_comment)}\n`;

    const trackback_url = comment_map['TRACKBACK_URL'];
    const trackback = _.isEmpty(trackback_url) ? "Not Provided" : _.escape(trackback_url);
    return `${comment_tooltip}Trackback: ${trackback}`;
  }

  function renderPipelineEntity(node) {
    var gui = '';
    if (node.view_type != null && node.view_type != undefined) {
      if (node.view_type == 'NO_PERMISSION') {
        return renderRestrictedPipeline(node);
      } else if (node.view_type == 'DELETED') {
        return renderDeletedPipeline(node);
      } else if (node.view_type == 'WARNING') {
        gui = renderWarning(node);
      }
    }

    var instancesCount;
    if (node.instances != null && node.instances != undefined) {
      gui += `<h3 title="${node.name}"><a href="${node.locator}">${node.name}</a></h3>`;
      if (node.can_edit) {
        var hasWarningClass = (node.view_type === 'WARNING') ? 'has-warning' : '';
        gui += `<div class="pipeline_actions ${hasWarningClass}"> <a class="icon16 setting" href="${node.edit_path}"></a> </div>`;
      }
      if (node.instances != undefined && node.instances.length > 0 && node.instances[0].stages) {
        gui += '<ul class="instances">';
        for (var i = 0; i < node.instances.length; i++) {
          gui += renderPipelineInstance(node.id, node.instances[i], node);
        }
        gui += '</ul>';
      }
      instancesCount = node.instances.length;
      if (instancesCount > 1) {
        gui += '<div class="show-more"><a href="#" class="';
        if (instancesCount > 3) {
          gui += 'xl';
        } else if (instancesCount > 2) {
          gui += 'l';
        }
        gui += `">${node.instances.length - 1} more...</a></div>`;
      }
    }
    gui += '<div class="actions">';
    gui += '<button class="pin" title="Keep dependencies highlighted" /></div>';
    return gui;
  }

  function renderRestrictedPipeline(node) {
    var gui = '';
    gui += `<h3 title="${node.name}" class="restricted">${node.name}</h3>`;
    if (node.message) {
      gui += `<div class="message restricted"><span>${_.escape(node.message)}</span></div>`;
    }
    gui += '<div class="actions restricted">';
    gui += '<button class="pin" title="Keep dependencies highlighted" /></div>';
    return gui;
  }

  function renderWarning(node) {
    var gui = '';
    if (node.message) {
      gui += `<div class="warning"><span>${_.escape(node.message)}</span></div>`;
    }
    return gui;
  }

  function renderDeletedPipeline(node) {
    var gui = '';
    gui += `<h3 title="${node.name}" class="deleted">${node.name}</h3>`;
    if (node.message) {
      gui += `<div class="message deleted"><span>${_.escape(node.message)}</span></div>`;
    }
    gui += '<div class="actions deleted"><button class="pin" title="Keep dependencies highlighted" /></div>';
    return gui;
  }

  function renderPipelineInstance(node_id, instance, node) {
    var gui = '<li class="instance">';
    if (instance.label != '') {
      if (isCurrent) {
        gui += `<h4 title="${_.escape(instance.label)}"><span class="pipeline_run_label">Instance: ${_.escape(instance.label)}</span></h4>`;
      } else {
        gui += `<h4 title="${_.escape(instance.label)}"><span class="pipeline_run_label">Instance: ${_.escape(instance.label)}</span><span class="vsm_link_wrapper"><a href="${instance.locator}">VSM</a></span></h4>`;
      }
    }
    if (instance.locator.trim() != "") {
      var duration = pipelineRunCompleted(instance) ? pipelineRunDuration(instance) : 'In Progress';
      gui += `<span class="duration">Duration: ${duration}</span>`;

      gui += '<ul class="stages">';
      var stagesCount = instance.stages.length;
      for (var i = 0; i < stagesCount; i++) {
        var stagesWidth = (node_id == current) ? 238 : 196;
        gui += '<li class="stage_bar ';
        gui += ((instance.stages[i].status != undefined) ? instance.stages[i].status : 'Unknown');
        if (instance.stages[i].status == 'Unknown') {
          gui += `" style="width:${(stagesWidth - (stagesCount * 4)) / stagesCount}px" title="${instance.stages[i].name}"></li>`;
        } else {
          var stageTitle = instance.stages[i].name;
          if (_.toInteger(instance.stages[i].duration) > 0) {
            stageTitle += ` (took ${moment.duration(instance.stages[i].duration, 's').humanizeForGoCD()})`;
          }

          var stageLocatorSplit = instance.stages[i].locator.split('/');
          var stageCounter = stageLocatorSplit.pop();
          var stageName = stageLocatorSplit.pop();
          var pipelineCounter = stageLocatorSplit.pop();
          var pipelineName = stageLocatorSplit.pop();

          gui += `" style="width:${(stagesWidth - (stagesCount * 4)) / stagesCount}px" title="${stageTitle}"><a href="#" onclick="window.getStageOverviewFor('${pipelineName}','${pipelineCounter}','${stageName}','${stageCounter}','${instance.stages[i].status}','${i}','${instance.stages.length}','${node.can_edit}','${node.template_name}')"></a></li>`;
          gui += `<div id="stage-overview-container-for-pipeline-${pipelineName}-${pipelineCounter}-stage-${stageName}-${stageCounter}"></div>`;
        }
      }
      gui += '</ul>';
    }

    if (instance.locator.trim() == "") {
      gui += `<div style='clear:both;' class='message waiting' title='${noInstanceMessage}'>`;
      gui += noInstanceMessage;
      gui += "</div>";
    }

    gui += '</li>';
    return gui;
  }

  function pipelineRunCompleted(instance) {
    for (var i = 0; i < instance.stages.length; i++) {
      if (['PASSED', 'FAILED', 'CANCELLED', 'UNKNOWN'].indexOf(instance.stages[i].status.toUpperCase()) < 0) {
        return false;
      }
    }
    return true;
  }

  function pipelineRunDuration(instance) {
    var stages = instance.stages;
    var duration = 0;
    for (var i = 0; i < stages.length; ++i) {
      duration += stages[i].duration;
    }
    return moment.duration(duration, 's').humanizeForGoCD();
  }

  function renderDummyEntity(node) {
    return `<h3><a href="#">${node.name}</a></h3>`;
  }

  // Edges =============================================================================================

  var dependencyArrows = [];
  var pinnedEntities = [];
  var currentZIndex = 0;

  function renderConnections() {
    svg = d3.select('#vsm-container').append('svg:svg').attr('id', 'svg').attr('width', 500).attr('height', 500).append('svg:g');
    parseConnections(levels);
    var endPoint;

    var line = d3.svg.line()
      .interpolate("basis")
      .x(function (d) {
        return d.x;
      })
      .y(function (d) {
        return d.y;
      });

    d3.select('svg').attr('width', maxWidth)
      .attr('height', maxHeight);


    svg.selectAll("path")
      .data(dependencyArrows)
      .enter().append("svg:path")
      .attr('d', function (d) {
        endPoint = d.pathData[d.pathData.length - 1];
        d.pathData = d.pathData.concat([
          {"x": (endPoint.x), "y": (endPoint.y)},
          {"x": (endPoint.x - 12), "y": (endPoint.y - 14)},
          {"x": (endPoint.x), "y": (endPoint.y)},
          {"x": (endPoint.x - 12), "y": (endPoint.y + 14)},
          {"x": (endPoint.x), "y": (endPoint.y)},
          {"x": (endPoint.x), "y": (endPoint.y)}
        ]);
        return line(d.pathData);
      })
      .attr('class', function (d) {
        return `dependency ${sanitizeVsmNodeId(d.source)} ${sanitizeVsmNodeId(d.target)}`;
      })
      .append('title')
      .text(function (d) {
        const sourceDependency = `#${d.source}`;
        if (!($(sourceDependency).hasClass('pipeline') || $(sourceDependency).hasClass('dummy'))) {
          return `${$(`#${sanitizeVsmNodeId(d.source)} h3`).attr('title')} -> ${d.target}`;
        } else {
          return `${d.source} -> ${d.target}`;
        }
      });

  }

  function parseConnections(levels) {
    var source, target, p1, p2, x1, x2, y1, y2;
    $.each(levels, function (i, level) {
      $.each(level.nodes, function (j, node) {
        source = $(Util.idToSelector(sanitizeVsmNodeId(node.id)));

        p1 = source.position();
        x1 = p1.left + source.outerWidth();
        y1 = p1.top + (source.outerHeight() / 2);
        if (node.id == current) {
          x1 += 0;
          y1 += 0;
        }
        $.each(node.dependents, function (k, dependent) {
          target = $(Util.idToSelector(sanitizeVsmNodeId(dependent)));
          p2 = target.position();
          x2 = p2.left;
          y2 = p2.top + (source.outerHeight() / 2);
          if (dependent == current) {
            x1 -= 0;
            y2 += 20;
          }
          if (node.id == current) {
            x1 += 0;
            y2 += -20;
          }
          addConnection(x1, y1, x2, y2, node.id, dependent);
        });
      });
    });
  }

  function addConnection(x1, y1, x2, y2, source, target) {
    maxWidth = maxWidth < (x2 + 500) ? x2 + 500 : maxWidth;
    maxHeight = maxHeight < (y2 + 150) ? y2 + 150 : maxHeight;
    maxHeight = maxHeight < (y1 + 150) ? y1 + 150 : maxHeight;
    var arrowData;
    if (y1 == y2 || Math.abs(y1 - y2) < 25) {
      arrowData = [
        {"x": x1, "y": y1},
        {"x": x2, "y": y2}
      ];
    } else if (y1 > y2) {
      arrowData = [
        {"x": x1, "y": y1},
        {"x": x1 + 25, "y": y1 - 5},
        {"x": x2 - 25, "y": y2 + 5},
        {"x": x2, "y": y2}
      ];
    } else if (y1 < y2) {
      arrowData = [
        {"x": x1, "y": y1},
        {"x": x1 + 25, "y": y1 + 5},
        {"x": x2 - 25, "y": y2 - 5},
        {"x": x2, "y": y2}
      ];
    }
    addDependencyArrow(source, target, arrowData, ($(Util.idToSelector(source)).text() === `dummy-${source}`));
  }

  function dependencyArrow(source, target, pathData) {
    this.source = source;
    this.target = target;
    this.pathData = pathData;
    this.zIndex = currentZIndex;

    this.setTarget = function (target) {
      this.target = target;
    };

    this.appendPath = function (pathData) {
      this.pathData = this.pathData.concat(pathData);
    };
  }

  function sortDependencyArrows(source, target) {
    source = sanitizeVsmNodeId(source);
    target = sanitizeVsmNodeId(target);

    $.each(dependencyArrows, function (i, arrow) {
      currentZIndex++;
      if (sanitizeVsmNodeId(arrow.source) == source && sanitizeVsmNodeId(arrow.target) == target) {
        arrow.zIndex = currentZIndex;
      } else if (sanitizeVsmNodeId(arrow.source) == source && target == 'dependency') {
        arrow.zIndex = currentZIndex;
      } else if (sanitizeVsmNodeId(arrow.target) == target && source == 'dependency') {
        arrow.zIndex = currentZIndex;
      }
    });

    dependencyArrows.sort(zIndexCompare);

    var sortSelector = '';

    $.each(dependencyArrows, function (i, e) {
      sortSelector += `.${sanitizeVsmNodeId(e.source)}.${sanitizeVsmNodeId(e.target)}, `;
    });

    d3.selectAll('path.dependency').sort(function (a, b) {
      return a.zIndex - b.zIndex;
    });
  }

  function zIndexCompare(a, b) {
    return a.zIndex - b.zIndex;
  }

  function pinEntity(entity) {
    pinnedEntities.splice(pinnedEntities.length, 0, entity);
    d3.select('svg#svg').selectAll('path.pinned').classed('pinned', false);
    $.each(pinnedEntities, function (i, e) {
      d3.select('svg#svg').selectAll(`path.${e}`).classed('pinned', true);
      sortDependencyArrows(e, 'dependency');
      sortDependencyArrows('dependency', e);
    });
  }

  function unpinEntity(entity) {
    pinnedEntities.splice(pinnedEntities.indexOf(entity), 1);
    d3.select('svg#svg').selectAll('path.pinned').classed('pinned', false);
    $.each(pinnedEntities, function (i, e) {
      d3.select('svg#svg').selectAll(`path.${e}`).classed('pinned', true);
      sortDependencyArrows(e, 'dependency');
      sortDependencyArrows('dependency', e);
    });
  }

  function addDependencyArrow(source, target, pathData, isDummy) {
    if (isDummy) {
      for (var i = 0; i < dependencyArrows.length; i++) {
        if (dependencyArrows[i].target == source) {
          dependencyArrows[i].setTarget(target);
          dependencyArrows[i].appendPath(pathData);
        }
      }
    } else {
      dependencyArrows.push(new dependencyArrow(source, target, pathData));
    }
  }

  // Minimap ===========================================================================================

  var context;
  var minimap = $('.pan');
  var miniKnob = $('.knob');
  var constrainer = $('.pan .constrainer');

  var minimapWidth;
  var minimapHeight;
  var ratio;

  function initMiniMap() {

    miniMapContainerSize();
    calculateScaleDownRatio();

    constrainer.width((maxWidth * ratio) + 4);
    constrainer.height((maxHeight * ratio) + 4);

    resizeKnob();
    toggleMiniMap();
    $(window).on('resize', function () {
      resizeKnob();
      toggleMiniMap();
    });

    renderPanCanvas();
  }

  function miniMapContainerSize() {
    if (maxHeight > 5000 && maxHeight < 10000) {
      minimap.height(300);
      $('.pan canvas').attr({'height': 300, 'width': 200});
    } else if (maxHeight > 10000) {
      minimap.height(450);
      $('.pan canvas').attr({'height': 450, 'width': 200});
    } else {
      $('.pan canvas').attr({'height': 150, 'width': 200});
    }
  }

  function calculateScaleDownRatio() {
    minimapWidth = minimap.width();
    minimapHeight = minimap.height();

    var priority = (maxHeight / maxWidth < 0.75) ? 'w' : 'h'; // checking 4:3 ratio

    if (priority == 'w') {
      ratio = minimapWidth / ((maxWidth > jContainer.width()) ? maxWidth : jContainer.width());
    } else {
      ratio = minimapHeight / ((maxHeight > jContainer.height()) ? maxHeight : jContainer.height());
    }
  }

  function toggleMiniMap() {
    const vsm = $('#vsm-container');
    if ((vsm.prop('scrollHeight') - vsm.height()) > 200) {
      minimap.show();
    } else if ((vsm.prop('scrollWidth') - vsm.width()) > 200) {
      minimap.show();
    } else {
      minimap.hide();
    }
  }

  function resizeKnob() {
    miniKnob.width(jContainer.width() * ratio);
    miniKnob.height(jContainer.height() * ratio);
  }

  function renderPanCanvas(levels) {
    var panCanvas = document.getElementById('canvas');
    if (panCanvas != undefined && panCanvas != null) {
      context = panCanvas.getContext('2d');
    }

    //scrollbar moves knob
    $(jContainer).on('scroll', setKnobPosition);

    constrainer.on('click', function (e) {
      if (e.target !== this) {
        return;
      }
      var top = e.clientY - $(this).offset().top - (miniKnob.height() / 2);
      var left = e.clientX - $(this).offset().left - (miniKnob.width() / 2);

      if (top + miniKnob.height() > constrainer.height()) {
        top = constrainer.height() - miniKnob.height() - 3;
      }
      if (left + miniKnob.width() > constrainer.width()) {
        left = constrainer.width() - miniKnob.width() - 3;
      }
      if (top < 1) {
        top = 0;
      }
      if (left < 0) {
        left = 0;
      }

      miniKnob.animate({left, top}, 'fast');
      scrollDocument(top / ratio, left / ratio);

    });

    function setKnobPosition() {
      var topPossible = constrainer.height() - miniKnob.height();
      var leftPossible = constrainer.width() - miniKnob.width();
      const vsm = $('#vsm-container');
      var top = (vsm.prop('scrollHeight') - vsm.height());
      var left = (vsm.prop('scrollWidth') - vsm.width());
      miniKnob.css({
        'top': vsm.scrollTop() * (topPossible / top),
        'left': vsm.scrollLeft() * (leftPossible / left)
      });
    }

    function scrollDocument(top, left) {
      jContainer.scrollTop(top).scrollLeft(left);
    }

    //knob moves scrollbar
    $('.pan .knob').draggable({
      cursor: "move", containment: ".constrainer", start() {
        $(jContainer).off('scroll');
      }, stop() {
        $(jContainer).on('scroll', setKnobPosition);
      }
    }).on('drag', function (event) {
      var knobPos = miniKnob.position();
      var knobX = knobPos.left;
      var knobY = knobPos.top;
      scrollDocument(knobY / ratio, knobX / ratio);
    });

    $('#vsm-container .vsm-entity').each(function (i, level) {
      var position = $(this).position();
      var x = position.left * ratio;
      var y = position.top * ratio;
      var w = $(this).outerWidth() * ratio;
      var h = $(this).outerHeight() * ratio;
      if ($(this).hasClass('current')) {
        if (context != null && context != undefined) {
          context.fillStyle = 'rgb(242,242,242)';
          context.fillRect(x, 0, w, minimap.height());
        }
      }
      if (!($(this).hasClass('dummy'))) {
        if (context != null && context != undefined) {
          context.fillStyle = 'rgb(255,255,255)';
          context.strokeStyle = 'rgb(60, 60, 60)';
          context.lineWidth = 1;
          context.beginPath();
          if ($(this).hasClass('material')) {//check if it is material, then we are rendering cirlce in VSM
            context.arc(x + (w / 2), y + (h / 2), h / 2, 0, 2 * Math.PI, false);
            context.fill();
            context.stroke();
          } else {
            context.fillRect(x, y, w, h);
            context.strokeRect(x + 1, y + 1, w - 1, h - 1);
          }
          context.closePath();

        }
      }
    });
  }

  function addBehaviors() {
    var currentExpanded;
    var currentExpandedLink;

    const vsmContainer = $('#vsm-container');
    $('#vsm-container .highlight').css({'height': maxHeight, 'min-height': vsmContainer.height() - 20}); // Expand

    // Keep current in viewport when initially loaded
    const currentPipeline = $('.pipeline.current');
    if (jContainer && currentPipeline && currentPipeline.position()) {
      jContainer.scrollLeft(currentPipeline.position().left - ($(window).width() / 2) + 100);
    }

    vsmContainer.find('.show-more a').on("click", function (event) {
      currentExpanded = $('#vsm-container .expanded').not($(this).closest('.vsm-entity'));
      if (currentExpanded.length > 0) {
        currentExpandedLink = currentExpanded.find('.show-more a');
        currentExpandedLink.html(currentExpandedLink.html().replace('less', 'more'));
        currentExpanded.removeClass('expanded xl l');
      }
      $(this).closest('.vsm-entity').toggleClass('expanded');
      if ($(this).hasClass('xl')) {
        $(this).closest('.vsm-entity').toggleClass('xl');
      }
      if ($(this).hasClass('l')) {
        $(this).closest('.vsm-entity').toggleClass('l');
      }
      if ($(this).html().indexOf('more') > -1) {
        $(this).html($(this).html().replace('more', 'less'));
      } else {
        $(this).html($(this).html().replace('less', 'more'));
      }
      return false;
    });

    $('.vsm-entity .pin').on("click", function (e) {
      e.stopPropagation();

      var _entity = $(this).closest('.vsm-entity');
      var _id = _entity.attr('id');
      if ($(this).hasClass('pinned')) {
        $(this).removeClass('pinned');
        _entity.removeClass('pinned');
        unpinEntity(_id);
      } else {
        $(this).addClass('pinned');
        _entity.addClass('pinned');
        pinEntity(_id);
      }
    });

    $('.vsm-entity').on('mouseenter', function () {
      var _id = $(this).attr('id');
      d3.select('svg#svg').selectAll(`path.${_id}`).classed('hovered', true);
      $(this).addClass('hovered');
      sortDependencyArrows(_id, 'dependency');
      sortDependencyArrows('dependency', _id);
    }).on('mouseleave', function () {
      var _id = $(this).attr('id');
      d3.select('svg#svg').selectAll(`path.${_id}`).classed('hovered', false);
      $(this).removeClass('hovered');
    });

    var material_names;
    var material_title;
    $('.vsm-entity .material_names').each(function () {
      $(this).attr('title', function () {
        material_names = $(this).find('span');
        material_title = '';
        material_names.each(function () {
          material_title += `${$(this).attr('data-title')}, `;
        });
        material_title = material_title.substring(0, material_title.length - 2);
        return material_title;
      });
    });

    d3.selectAll('path.dependency')
      .on('mouseover', function (d) {
        d3.selectAll(`#${d.source}`).classed('hovered', true);
        d3.selectAll(`#${d.target}`).classed('hovered', true);
        d3.select(this).classed('hovered', true);
        sortDependencyArrows(d.source, d.target);
      })
      .on('mouseout', function (d) {
        d3.selectAll(`#${d.source}`).classed('hovered', false);
        d3.selectAll(`#${d.target}`).classed('hovered', false);
        d3.select(this).classed('hovered', false);
      });
  }
};
