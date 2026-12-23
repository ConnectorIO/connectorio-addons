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
package org.connectorio.addons.binding.mbus.internal.handler.source;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.connectorio.pdk.mbus.transport.MBusTransport;
import org.connectorio.pdk.transport.TransportListener;

/**
 * Transport connected to a simulated meter which answers requests given in hex form.
 */
public class MemoryTransport implements MBusTransport {

  private final Function<String, String> meter;
  public final List<String> written = new ArrayList<>();
  private volatile TransportListener listener;

  public MemoryTransport(Function<String, String> meter) {
    this.meter = meter;
  }

  @Override
  public void open(TransportListener listener) {
    this.listener = listener;
  }

  public void receive(byte[] data) {
    listener.received(data, 0, data.length);
  }

  @Override
  public void write(byte[] data, int offset, int length) {
    StringBuilder request = new StringBuilder();
    for (int index = offset; index < offset + length; index++) {
      request.append(String.format("%02X", data[index] & 0xFF));
    }
    written.add(request.toString());
    String response = meter.apply(request.toString());
    if (response != null) {
      receive(hex(response));
    }
  }

  @Override
  public void setBaudRate(int baudRate) {
  }

  @Override
  public boolean isOpen() {
    return listener != null;
  }

  @Override
  public void close() {
    listener = null;
  }

  public static byte[] hex(String value) {
    String digits = value.replace(" ", "");
    byte[] result = new byte[digits.length() / 2];
    for (int index = 0; index < result.length; index++) {
      result[index] = (byte) Integer.parseInt(digits.substring(2 * index, 2 * index + 2), 16);
    }
    return result;
  }

  /**
   * @param content control field, address and user data of a long frame
   */
  public static String longFrame(String content) {
    byte[] bytes = hex(content);
    int checksum = 0;
    for (byte value : bytes) {
      checksum += value;
    }
    return String.format("68%02X%02X68%s%02X16", bytes.length, bytes.length, content.replace(" ", ""), checksum & 0xFF);
  }

}
