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
package com.thoughtworks.go.config;

import com.thoughtworks.go.util.SafeXmlFactories;
import com.thoughtworks.go.util.TimeProvider;
import com.thoughtworks.go.util.XmlUtils;
import org.jdom2.Element;
import org.jetbrains.annotations.VisibleForTesting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.*;
import java.net.URL;
import java.nio.file.Files;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static com.thoughtworks.go.util.ExceptionUtils.bomb;
import static com.thoughtworks.go.util.ExceptionUtils.bombIfNull;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/**
 * Understands how to migrate from a previous version of config
 */
@Component
public class GoConfigMigration {
    private static final Logger LOG = LoggerFactory.getLogger(GoConfigMigration.class.getName());
    private static final DateTimeFormatter BACKUP_FILE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss");
    private static final int XPATH_EXPRESSION_OPERATION_LIMIT = 200;

    private final TimeProvider timeProvider;

    @Autowired
    public GoConfigMigration(final TimeProvider timeProvider) {
        this.timeProvider = timeProvider;
    }

    public File revertFileToVersion(File configFile, GoConfigRevision currentConfigRevision) {
        File backupFile = invalidBackupFileFor(configFile);
        try {
            backup(configFile, backupFile);
            Files.writeString(configFile.toPath(), currentConfigRevision.getContent(), UTF_8);
        } catch (IOException e1) {
            throw new RuntimeException(String.format("Could not write to config file '%s'.", configFile.getAbsolutePath()), e1);
        }

        return backupFile;
    }

    public String upgradeIfNecessary(String content) {
        return upgrade(content, getCurrentSchemaVersion(content), GoConfigSchema.VERSION);
    }

    private void backup(File configFile, File backupFile) throws IOException {
        Files.copy(configFile.toPath(), backupFile.toPath(), REPLACE_EXISTING);
        LOG.info("Config file is backed up, location: {}", backupFile.getAbsolutePath());
    }

    private File invalidBackupFileFor(File configFile) {
        return new File(configFile + ".invalid." + BACKUP_FILE_FORMATTER.format(timeProvider.currentTime().atZone(ZoneId.systemDefault())));
    }

    @VisibleForTesting
    String upgrade(String content, int currentVersion, int targetVersion) {
        LOG.info("Upgrading config file from version {} to version {}", currentVersion, targetVersion);
        validate(content, currentVersion);
        for (int version = currentVersion + 1; version <= targetVersion; version++) {
            content = upgrade(content, upgradeScript(version));
            validate(content, version);
        }
        LOG.info("Finished upgrading config file");
        return content;
    }

    private void validate(String content, int version) {
        try {
            XmlUtils.buildValidatedXmlDocument(content, GoConfigSchema.getSchema(version));
        } catch (Exception e) {
            throw bomb("Go config file with version " + version + " is invalid. Unable to upgrade.", e);
        }
    }

    private String upgrade(String originalContent, URL upgradeScript) {
        try {
            StringWriter convertedConfig = new StringWriter(originalContent.length());
            transformer(upgradeScript).transform(new StreamSource(new StringReader(originalContent)), new StreamResult(convertedConfig));
            return convertedConfig.toString();
        } catch (TransformerException e) {
            throw bomb("Couldn't transform configuration file using upgrade script " + upgradeScript.getPath(), e);
        } catch (IOException e) {
            throw bomb("Couldn't write converted config file", e);
        }
    }

    private URL upgradeScript(int version) {
        String scriptFile = version + ".xsl";
        URL xsl = GoConfigMigration.class.getResource("/upgrades/" + scriptFile);
        bombIfNull(xsl, () -> "Config File upgrade script named " + scriptFile + " is missing. Unable to perform upgrade.");
        return xsl;
    }

    private Transformer transformer(URL upgradeScriptLocation) throws IOException {
        try (InputStream xslt = upgradeScriptLocation.openStream()) {
            TransformerFactory factory = SafeXmlFactories.newTransformerFactory();
            factory.setAttribute("jdk.xml.xpathExprOpLimit", XPATH_EXPRESSION_OPERATION_LIMIT);
            factory.setFeature("jdk.xml.enableExtensionFunctions", true);
            return factory.newTransformer(new StreamSource(xslt));
        } catch (TransformerConfigurationException tce) {
            throw bomb("Couldn't parse XSL template " + upgradeScriptLocation.getPath(), tce);
        }
    }

    private int getCurrentSchemaVersion(String content) {
        try {
            Element root = XmlUtils.buildXmlDocument(content).getRootElement();

            String schemaVersion = "schemaVersion";
            String currentVersion = root.getAttributeValue(schemaVersion) == null ? "0" : root.getAttributeValue(schemaVersion);
            return Integer.parseInt(currentVersion);
        } catch (Exception e) {
            throw bomb(e);
        }
    }
}
