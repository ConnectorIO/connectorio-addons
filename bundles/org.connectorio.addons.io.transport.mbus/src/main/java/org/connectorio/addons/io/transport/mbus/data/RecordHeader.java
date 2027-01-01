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
package org.connectorio.addons.io.transport.mbus.data;

import java.util.Arrays;
import org.connectorio.pdk.buffer.ByteSlice;
import org.connectorio.pdk.mbus.decoder.MBusRecord;

/**
 * Splits record header (DIF, DIFE, VIF, VIFE) into data information block and value information block, in the
 * same way as earlier versions of bindings identified channels.
 */
public final class RecordHeader {

  private static final int EXTENSION = 0x80;

  private RecordHeader() {
  }

  public static byte[] dib(MBusRecord record) {
    return dib(record.getHeader());
  }

  public static byte[] vib(MBusRecord record) {
    return vib(record.getHeader());
  }

  public static byte[] dib(ByteSlice header) {
    byte[] bytes = header.toByteArray();
    return Arrays.copyOf(bytes, dibLength(bytes));
  }

  public static byte[] vib(ByteSlice header) {
    byte[] bytes = header.toByteArray();
    return Arrays.copyOfRange(bytes, dibLength(bytes), bytes.length);
  }

  static int dibLength(byte[] header) {
    int index = 0;
    while (index < header.length && (header[index] & EXTENSION) != 0) {
      index++;
    }
    return Math.min(index + 1, header.length);
  }

}
