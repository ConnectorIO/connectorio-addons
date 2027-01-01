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

import org.connectorio.addons.io.transport.serial.config.DataBits;
import org.connectorio.addons.io.transport.serial.config.FlowControl;
import org.connectorio.addons.io.transport.serial.config.Parity;
import org.connectorio.addons.io.transport.serial.config.SerialPortConfig;
import org.connectorio.addons.io.transport.serial.config.StopBits;
import org.connectorio.pdk.transport.SerialSettings;
import org.junit.jupiter.api.Test;

class SerialSettingsMapperTest {

  static final SerialSettings DEFAULTS = new SerialSettings(2400, 8, SerialSettings.Parity.EVEN, SerialSettings.StopBits.ONE);

  @Test
  void keepsDefaultsWhenNotConfigured() {
    assertThat(SerialSettingsMapper.map(config(null, null, null, null), DEFAULTS)).isEqualTo(DEFAULTS);
  }

  @Test
  void overridesConfiguredElements() {
    assertThat(SerialSettingsMapper.map(config(9600, DataBits.DATABITS_7, StopBits.STOPBITS_2, Parity.PARITY_NONE), DEFAULTS))
      .isEqualTo(new SerialSettings(9600, 7, SerialSettings.Parity.NONE, SerialSettings.StopBits.TWO));
    assertThat(SerialSettingsMapper.map(config(0, null, StopBits.STOPBITS_1_5, Parity.PARITY_ODD), DEFAULTS))
      .isEqualTo(new SerialSettings(2400, 8, SerialSettings.Parity.ODD, SerialSettings.StopBits.ONE_AND_HALF));
  }

  static SerialPortConfig config(Integer baudRate, DataBits dataBits, StopBits stopBits, Parity parity) {
    return new SerialPortConfig() {
      @Override
      public String getSerialPort() {
        return "/dev/ttyUSB0";
      }

      @Override
      public Integer getBaudRate() {
        return baudRate;
      }

      @Override
      public DataBits getDataBits() {
        return dataBits;
      }

      @Override
      public StopBits getStopBits() {
        return stopBits;
      }

      @Override
      public Parity getParity() {
        return parity;
      }

      @Override
      public FlowControl getFlowControl() {
        return null;
      }
    };
  }

}
