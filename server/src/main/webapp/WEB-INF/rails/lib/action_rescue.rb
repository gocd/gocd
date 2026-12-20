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
    rescue_from StandardError, java.lang.Exception, with: :render_error_for_exception
  end

  private

  def render_error_for_exception(exception)
    status = ActionDispatch::ExceptionWrapper.status_code_for_exception(exception.class.name)
    if status >= 500
      Rails.logger.error(format_exception(exception))
      render_error_template 'Server error occurred. Check log for details.', status
    else
      Rails.logger.warn("#{exception.class}: #{exception.message} for #{request.method} #{request.path}")
      render_error_template "#{Rack::Utils::HTTP_STATUS_CODES[status]}. Please reload the page and try again.", status
    end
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
