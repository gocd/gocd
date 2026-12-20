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

module ActionRescue
  extend ActiveSupport::Concern

  included do
    rescue_from StandardError, java.lang.Exception, with: :render_server_error
    rescue_from ActionController::InvalidAuthenticityToken, with: :render_invalid_authenticity_token
  end

  private

  def render_server_error(exception)
    Rails.logger.error(format_exception(exception))
    render_error_template 'Server error occurred. Check log for details.', 500
  end

  def render_invalid_authenticity_token(exception)
    Rails.logger.warn("#{exception.class}: #{exception.message} for #{request.method} #{request.path}")
    render_error_template 'Your request could not be verified. Please reload the page and try again.', 422
  end

  def format_exception(exception)
    if exception.is_a?(java.lang.Throwable)
      writer = java.io.StringWriter.new
      exception.printStackTrace(java.io.PrintWriter.new(writer))
      writer.toString
    else
      "#{exception.class}: #{exception.message}\n#{Array(exception.backtrace).join("\n")}"
    end
  end
end
