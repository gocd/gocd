#
# Copyright Thoughtworks, Inc.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

require_relative "boot"

require "rails"
require "action_controller/railtie"
require "action_view/railtie"
require "sprockets/railtie"

# Require the gems listed in Gemfile, including any gems
# you've limited to :test, :development, or :production.
Bundler.require(*Rails.groups(assets: %w[development test]))

module Go
  class Application < Rails::Application
    config.load_defaults 7.2

    # Load extensions which cannot be auto-loaded. These patch Java server classes for use in views at
    # server runtime, and are unwanted (GoCD classes are not on the classpath) when booting solely to
    # generate assets
    unless ENV["RAILS_GROUPS"] =~ /assets/
      require_relative '../lib/extensions/case_insensitive_string'
      require_relative '../lib/extensions/java_util_date'
      require_relative '../lib/extensions/route_ext'
    end

    # Please, add to the `ignore` list any other `lib` subdirectories that do
    # not contain `.rb` files, or that should not be reloaded or eager loaded.
    # Common ones are `templates`, `generators`, or `middleware`, for example.
    config.autoload_lib(ignore: %w[assets tasks extensions])

    # Configuration for the application, engines, and railties goes here.
    #
    # These settings can be overridden in specific environments using the files
    # in config/environments, which are processed later.
    #
    # config.time_zone = "Central Time (US & Canada)"
    # config.eager_load_paths << Rails.root.join("extras")

    # Rails does not load lib/* by default. Forcing it to do so.
    config.autoload_paths += Dir[
      Rails.root.join("lib"),
      Rails.root.join("app", "models"),
      Rails.root.join("app", "presenters")
    ]

    # Add catch-all route, after all Rails routes and Engine routes are initialized.
    initializer :add_catch_all_route, :after => :add_routing_paths do |app|
      app.routes.append do
        match "*url", via: :all, to: "application#unresolved"
      end
    end

    if ENV["RAILS_GROUPS"] =~ /assets/
      # slf4j is not on the classpath when booting solely to generate assets or routes
      config.logger = ActiveSupport::Logger.new($stdout)
    else
      require Rails.root.join("lib", "slf4j_logger.rb")
      config.logger = Slf4jLogger::Logger.new("com.thoughtworks.go.server.Rails")
    end

    config.generators do |g|
      g.test_framework        :rspec, :fixture_replacement => nil
    end

    config.action_controller.include_all_helpers  = true
    config.action_controller.per_form_csrf_tokens = false

    # Disable default headers in rails, since they are added from other filters like DefaultHeadersFilter
    config.action_dispatch.default_headers = {}

    # Also see css-loader.ts for similar config for Webpack
    if config.respond_to?(:sass)
      config.sass.quiet_deps = false # Want to know if dependencies will break with Dart Sass 2.0
      # Only warn for deprecations to be removed in Dart Sass 2.0 (i.e. 'dart-sass-2'); silence those due in 3.0. Webpack is
      # already on Sass 2.x, but the sass-embedded gem is stuck at 1.102.0 (later versions need Ruby >= 3.2) until JRuby 10.
      config.sass.silence_deprecations = %w[import global-builtin if-function color-module-compat]
    end
  end
end
