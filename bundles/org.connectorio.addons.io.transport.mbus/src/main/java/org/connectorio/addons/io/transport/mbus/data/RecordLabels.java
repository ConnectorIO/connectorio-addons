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

import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.connectorio.pdk.mbus.protocol.MBusFunction;

public final class RecordLabels {

  private RecordLabels() {
  }

  /**
   * Readable description of a record, for example "Maximum volume tariff 1 storage 2".
   */
  public static String label(MBusRecord record) {
    StringBuilder label = new StringBuilder(function(record.getFunction()))
      .append(' ').append(record.getQuantity().name().toLowerCase().replace('_', ' '));
    if (record.getTariff() != 0) {
      label.append(" tariff ").append(record.getTariff());
    }
    if (record.getStorageNumber() != 0) {
      label.append(" storage ").append(record.getStorageNumber());
    }
    if (record.getSubUnit() != 0) {
      label.append(" unit ").append(record.getSubUnit());
    }
    for (int index = 0; index < record.getQualifierCount(); index++) {
      label.append(String.format(" Q%02X", record.getQualifier(index)));
    }
    return label.toString();
  }

  private static String function(MBusFunction function) {
    if (function == null) {
      return "Unknown";
    }
    switch (function) {
      case INSTANTANEOUS:
        return "Present";
      case MAXIMUM:
        return "Maximum";
      case MINIMUM:
        return "Minimum";
      default:
        return "Error";
    }
  }

}
