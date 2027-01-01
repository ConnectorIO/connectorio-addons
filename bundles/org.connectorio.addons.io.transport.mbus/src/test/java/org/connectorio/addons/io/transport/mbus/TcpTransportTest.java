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

import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.TimeUnit;
import org.connectorio.addons.io.transport.mbus.OpenHABSerialTransportTest.Listener;
import org.connectorio.pdk.transport.SerialSettings;
import org.junit.jupiter.api.Test;

class TcpTransportTest {

  @Test
  void exchangesDataWithServer() throws Exception {
    try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      TcpTransport transport = new TcpTransport(InetAddress.getLoopbackAddress().getHostAddress(), server.getLocalPort(), 2000);
      Listener listener = new Listener(2);
      transport.open(listener);
      // settings are kept, gateway owns the line
      SerialSettings settings = new SerialSettings(2400, 8, SerialSettings.Parity.EVEN, SerialSettings.StopBits.ONE);
      transport.configure(settings);
      assertThat(transport.getSettings()).isEqualTo(settings);

      try (Socket client = server.accept()) {
        client.getOutputStream().write(new byte[] {0x68, 0x16});
        client.getOutputStream().flush();
        assertThat(listener.received.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(listener.data.toByteArray()).containsExactly(0x68, 0x16);

        transport.write(new byte[] {0x10, 0x5B, 0x01, 0x5C, 0x16}, 0, 5);
        InputStream input = client.getInputStream();
        byte[] request = new byte[5];
        int read = 0;
        while (read < request.length) {
          read += input.read(request, read, request.length - read);
        }
        assertThat(request).containsExactly(0x10, 0x5B, 0x01, 0x5C, 0x16);
      }

      // remote side closed connection
      assertThat(listener.failed.await(5, TimeUnit.SECONDS)).isTrue();
      assertThat(transport.isOpen()).isFalse();
      transport.close();
    }
  }

}
