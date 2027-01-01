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

import org.connectorio.addons.io.transport.serial.config.DataBits;
import org.connectorio.addons.io.transport.serial.config.Parity;
import org.connectorio.addons.io.transport.serial.config.SerialPortConfig;
import org.connectorio.addons.io.transport.serial.config.StopBits;
import org.connectorio.pdk.transport.SerialSettings;

/**
 * Turns serial port configuration of things into PDK settings. Elements which are not set keep values of given defaults.
 */
public final class SerialSettingsMapper {

  private SerialSettingsMapper() {
  }

  public static SerialSettings map(SerialPortConfig config, SerialSettings defaults) {
    int baudRate = config.getBaudRate() != null && config.getBaudRate() > 0 ? config.getBaudRate() : defaults.getBaudRate();
    int dataBits = config.getDataBits() != null ? dataBits(config.getDataBits()) : defaults.getDataBits();
    SerialSettings.StopBits stopBits = config.getStopBits() != null ? stopBits(config.getStopBits()) : defaults.getStopBits();
    SerialSettings.Parity parity = config.getParity() != null ? parity(config.getParity()) : defaults.getParity();
    return new SerialSettings(baudRate, dataBits, parity, stopBits);
  }

  static int dataBits(DataBits dataBits) {
    switch (dataBits) {
      case DATABITS_5:
        return 5;
      case DATABITS_6:
        return 6;
      case DATABITS_7:
        return 7;
      default:
        return 8;
    }
  }

  static SerialSettings.StopBits stopBits(StopBits stopBits) {
    switch (stopBits) {
      case STOPBITS_2:
        return SerialSettings.StopBits.TWO;
      case STOPBITS_1_5:
        return SerialSettings.StopBits.ONE_AND_HALF;
      default:
        return SerialSettings.StopBits.ONE;
    }
  }

  static SerialSettings.Parity parity(Parity parity) {
    switch (parity) {
      case PARITY_ODD:
        return SerialSettings.Parity.ODD;
      case PARITY_EVEN:
        return SerialSettings.Parity.EVEN;
      case PARITY_MARK:
        return SerialSettings.Parity.MARK;
      case PARITY_SPACE:
        return SerialSettings.Parity.SPACE;
      default:
        return SerialSettings.Parity.NONE;
    }
  }

}
