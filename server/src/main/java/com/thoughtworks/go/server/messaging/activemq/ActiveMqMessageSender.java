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
package com.thoughtworks.go.server.messaging.activemq;

import com.thoughtworks.go.server.messaging.GoMessage;
import com.thoughtworks.go.server.messaging.MessageSender;
import jakarta.jms.JMSException;
import jakarta.jms.MessageProducer;
import jakarta.jms.ObjectMessage;
import jakarta.jms.Session;

import static com.thoughtworks.go.util.ExceptionUtils.bomb;

public class ActiveMqMessageSender implements MessageSender {
    private final Session session;
    private final MessageProducer producer;

    public ActiveMqMessageSender(Session session, MessageProducer producer) {
        this.session = session;
        this.producer = producer;
    }

    private ObjectMessage toObjectMessage(GoMessage message) throws JMSException {
        ObjectMessage objectMessage = session.createObjectMessage(message);
        String group = message.messageGroupId();
        if (group != null) {
            objectMessage.setStringProperty("JMSXGroupID", group);
        }
        return objectMessage;
    }

    @Override
    public void sendMessage(GoMessage message) {
        try {
            producer.send(toObjectMessage(message));
        } catch (JMSException e) {
            throw bomb(e);
        }
    }

    @Override
    public void sendMessage(GoMessage goMessage, long timeToLive) {
        try {
            producer.send(toObjectMessage(goMessage), producer.getDeliveryMode(), producer.getPriority(), timeToLive);
        } catch (JMSException e) {
            throw bomb(e);
        }
    }
}
