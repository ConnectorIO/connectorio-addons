/*
 * Copyright (C) 2026-2026 ConnectorIO Sp. z o.o.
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
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.connectorio.addons.io.transport.mbus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.connectorio.pdk.transport.SerialSettings;
import org.connectorio.pdk.transport.TransportListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.openhab.core.io.transport.serial.SerialPort;
import org.openhab.core.io.transport.serial.SerialPortIdentifier;
import org.openhab.core.io.transport.serial.SerialPortManager;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OpenHABSerialTransportTest {

  @Mock
  SerialPortManager manager;
  @Mock
  SerialPortIdentifier identifier;
  @Mock
  SerialPort port;

  @Test
  void deliversDataAndWrites() throws Exception {
    PipedOutputStream device = new PipedOutputStream();
    ByteArrayOutputStream sent = new ByteArrayOutputStream();
    setUp(new PipedInputStream(device), sent);

    Listener listener = new Listener(3);
    OpenHABSerialTransport transport = new OpenHABSerialTransport(manager, "/dev/ttyUSB0");
    transport.configure(new SerialSettings(2400, 8, SerialSettings.Parity.EVEN, SerialSettings.StopBits.ONE));
    transport.open(listener);
    verify(port).setSerialPortParams(2400, 8, SerialPort.STOPBITS_1, SerialPort.PARITY_EVEN);

    device.write(new byte[] {0x10, 0x20, 0x30});
    device.flush();
    assertThat(listener.received.await(5, TimeUnit.SECONDS)).isTrue();
    assertThat(listener.data.toByteArray()).containsExactly(0x10, 0x20, 0x30);

    transport.write(new byte[] {0x01, 0x02, 0x03}, 1, 2);
    assertThat(sent.toByteArray()).containsExactly(0x02, 0x03);

    transport.close();
    assertThat(transport.isOpen()).isFalse();
    verify(port).close();
    assertThat(listener.failure.get()).isNull();
  }

  @Test
  void reportsDisconnection() throws Exception {
    setUp(new InputStream() {
      @Override
      public int read() {
        return -1;
      }
    }, new ByteArrayOutputStream());

    Listener listener = new Listener(1);
    OpenHABSerialTransport transport = new OpenHABSerialTransport(manager, "/dev/ttyUSB0");
    transport.open(listener);
    assertThat(listener.failed.await(5, TimeUnit.SECONDS)).isTrue();
    assertThat(listener.failure.get()).hasMessageContaining("disconnected");
    assertThat(transport.isOpen()).isFalse();
    transport.close();
  }

  @Test
  void failsForUnknownPort() {
    OpenHABSerialTransport transport = new OpenHABSerialTransport(manager, "/dev/missing");
    assertThatThrownBy(() -> transport.open(new Listener(1))).isInstanceOf(IOException.class)
      .hasMessageContaining("/dev/missing");
  }

  private void setUp(InputStream input, ByteArrayOutputStream output) throws Exception {
    when(manager.getIdentifier("/dev/ttyUSB0")).thenReturn(identifier);
    when(identifier.open(anyString(), anyInt())).thenReturn(port);
    when(port.getInputStream()).thenReturn(input);
    when(port.getOutputStream()).thenReturn(output);
  }

  static class Listener implements TransportListener {
    final ByteArrayOutputStream data = new ByteArrayOutputStream();
    final CountDownLatch received;
    final CountDownLatch failed = new CountDownLatch(1);
    final AtomicReference<IOException> failure = new AtomicReference<>();

    Listener(int expected) {
      this.received = new CountDownLatch(expected);
    }

    @Override
    public void received(byte[] bytes, int offset, int length) {
      data.write(bytes, offset, length);
      for (int index = 0; index < length; index++) {
        received.countDown();
      }
    }

    @Override
    public void failed(IOException cause) {
      failure.set(cause);
      failed.countDown();
    }
  }

}
