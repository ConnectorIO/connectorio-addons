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
package org.connectorio.addons.binding.wmbus.internal.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.connectorio.addons.binding.wmbus.internal.config.BridgeConfig;
import org.connectorio.addons.binding.wmbus.internal.config.Receiver;
import org.connectorio.pdk.mbus.wireless.AmberTransport;
import org.connectorio.pdk.mbus.wireless.ImstTransport;
import org.connectorio.pdk.mbus.wireless.PlainTransport;
import org.connectorio.pdk.mbus.wireless.RadioCraftsTransport;
import org.connectorio.pdk.mbus.wireless.WMBusFrameFormat;
import org.connectorio.pdk.mbus.wireless.WMBusMode;
import org.connectorio.pdk.mbus.wireless.WMBusTransport;
import org.connectorio.pdk.transport.SerialSettings;
import org.connectorio.pdk.transport.SerialTransport;
import org.connectorio.pdk.transport.TransportListener;
import org.junit.jupiter.api.Test;

class WMBusTransportFactoryTest {

  final WMBusTransportFactory factory = new WMBusTransportFactory();
  final List<SerialSettings> defaults = new ArrayList<>();
  final Function<SerialSettings, SerialSettings> settings = value -> {
    defaults.add(value);
    return value;
  };

  @Test
  void createsCommandReceivers() {
    assertThat(factory.create(config(Receiver.AMBER, WMBusMode.C), new Port(), settings)).isInstanceOf(AmberTransport.class);
    assertThat(factory.create(config(Receiver.IMST, null), new Port(), settings)).isInstanceOf(ImstTransport.class);
    assertThat(factory.create(config(Receiver.RADIO_CRAFTS, WMBusMode.S), new Port(), settings)).isInstanceOf(RadioCraftsTransport.class);
    assertThat(defaults).containsExactly(AmberTransport.DEFAULT_SETTINGS, ImstTransport.DEFAULT_SETTINGS,
      RadioCraftsTransport.DEFAULT_SETTINGS);
  }

  @Test
  void createsPlainReceiver() {
    BridgeConfig config = config(Receiver.PLAIN, null);
    config.frameFormat = WMBusFrameFormat.B;
    config.trailingBytes = 2;
    config.initialization = "FF 00";

    WMBusTransport transport = factory.create(config, new Port(), settings);
    assertThat(transport).isInstanceOf(PlainTransport.class);
    assertThat(transport.getFrameFormat()).isEqualTo(WMBusFrameFormat.B);
    assertThat(transport.getTrailingBytes()).isEqualTo(2);
    assertThat(defaults).containsExactly(PlainTransport.DEFAULT_SETTINGS);
  }

  @Test
  void plainReceiverDefaultsToFramesWithoutCrc() {
    WMBusTransport transport = factory.create(config(Receiver.PLAIN, null), new Port(), settings);
    assertThat(transport.getFrameFormat()).isEqualTo(WMBusFrameFormat.NO_CRC);
    assertThat(transport.getTrailingBytes()).isZero();
  }

  @Test
  void rejectsInvalidConfiguration() {
    assertThatThrownBy(() -> factory.create(config(null, null), new Port(), settings))
      .isInstanceOf(IllegalArgumentException.class);
    BridgeConfig config = config(Receiver.PLAIN, null);
    config.initialization = "not hex";
    assertThatThrownBy(() -> factory.create(config, new Port(), settings))
      .isInstanceOf(IllegalArgumentException.class);
  }

  static BridgeConfig config(Receiver receiver, WMBusMode mode) {
    BridgeConfig config = new BridgeConfig();
    config.manufacturer = receiver;
    config.mode = mode;
    return config;
  }

  static class Port implements SerialTransport {
    SerialSettings settings;

    @Override
    public void configure(SerialSettings settings) {
      this.settings = settings;
    }

    @Override
    public SerialSettings getSettings() {
      return settings;
    }

    @Override
    public void setRts(boolean on) {
    }

    @Override
    public void setDtr(boolean on) {
    }

    @Override
    public void open(TransportListener listener) {
    }

    @Override
    public void write(byte[] data, int offset, int length) {
    }

    @Override
    public boolean isOpen() {
      return false;
    }

    @Override
    public void close() {
    }
  }

}
