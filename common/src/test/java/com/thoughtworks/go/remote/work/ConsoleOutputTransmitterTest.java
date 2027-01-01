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
package com.thoughtworks.go.remote.work;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class ConsoleOutputTransmitterTest {
    @Mock
    private ConsoleAppender consoleAppender;
    private ConsoleOutputTransmitter transmitter;

    @BeforeEach
    public void setup() {
        transmitter = new ConsoleOutputTransmitter(consoleAppender, 0, TimeUnit.SECONDS, mock(ScheduledThreadPoolExecutor.class));
    }

    @AfterEach
    public void tearDown() {
        transmitter.close();
    }

    @Test
    public void shouldFlushContentsInBufferToServerInOneGo() throws Exception {

        ArgumentCaptor<String> requestArgumentCaptor = ArgumentCaptor.forClass(String.class);
        doNothing().when(consoleAppender).append(requestArgumentCaptor.capture());

        transmitter.consumeLine("first line");
        transmitter.consumeLine("second line");

        transmitter.flushToServer();

        verify(consoleAppender).append(any());
        assertThat(requestArgumentCaptor.getValue()).contains("first line\n");
        assertThat(requestArgumentCaptor.getValue()).contains("second line\n");
    }

    @Test
    public void shouldNotFlushToServerWhenBufferIsEmpty() throws Exception {
        transmitter.flushToServer();

        verify(consoleAppender, never()).append(any());
    }

    @Test
    public void shouldWaitForContentsBeingFlushedInBackgroundWhenClosing() throws Exception {
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch allowSend = new CountDownLatch(1);
        doAnswer(invocation -> {
            sending.countDown();
            assertThat(allowSend.await(10, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(consoleAppender).append(any());

        transmitter.consumeLine("last line");
        CompletableFuture<Void> flush = CompletableFuture.runAsync(transmitter);
        assertThat(sending.await(10, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Void> close = CompletableFuture.runAsync(transmitter::close);
        assertThatThrownBy(() -> close.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);

        allowSend.countDown();
        CompletableFuture.allOf(flush, close).get(10, TimeUnit.SECONDS);
        verify(consoleAppender).append(any());
    }
}
