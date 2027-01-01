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
import org.openhab.core.util.HexUtils;

/**
 * Creates transport of receiver (radio interface) configured for bridge.
 */
public class WMBusTransportFactory {

  public static final WMBusMode DEFAULT_MODE = WMBusMode.T;

  /**
   * @param config bridge configuration.
   * @param port underlying port.
   * @param settings computes serial settings from default settings of receiver.
   * @throws IllegalArgumentException when configuration is incomplete or invalid.
   */
  public WMBusTransport create(BridgeConfig config, SerialTransport port, Function<SerialSettings, SerialSettings> settings) {
    if (config.manufacturer == null) {
      throw new IllegalArgumentException("Manufacturer must be set");
    }
    WMBusMode mode = config.mode == null ? DEFAULT_MODE : config.mode;
    switch (config.manufacturer) {
      case AMBER:
        return new AmberTransport(port, settings.apply(AmberTransport.DEFAULT_SETTINGS), mode);
      case IMST:
        return new ImstTransport(port, settings.apply(ImstTransport.DEFAULT_SETTINGS), mode);
      case RADIO_CRAFTS:
        return new RadioCraftsTransport(port, settings.apply(RadioCraftsTransport.DEFAULT_SETTINGS), mode);
      default:
        return plain(config, port, settings.apply(PlainTransport.DEFAULT_SETTINGS));
    }
  }

  private static WMBusTransport plain(BridgeConfig config, SerialTransport port, SerialSettings settings) {
    if (config.trailingBytes < 0) {
      throw new IllegalArgumentException("Number of trailing bytes can not be negative");
    }
    WMBusFrameFormat format = config.frameFormat == null ? WMBusFrameFormat.NO_CRC : config.frameFormat;
    byte[] initialization = new byte[0];
    if (config.initialization != null && !config.initialization.isBlank()) {
      try {
        initialization = HexUtils.hexToBytes(config.initialization.trim().replace(" ", ""));
      } catch (IllegalArgumentException e) {
        throw new IllegalArgumentException("Initialization must be given in hex form");
      }
    }
    return new PlainTransport(port, settings, format, config.trailingBytes, initialization);
  }

}
