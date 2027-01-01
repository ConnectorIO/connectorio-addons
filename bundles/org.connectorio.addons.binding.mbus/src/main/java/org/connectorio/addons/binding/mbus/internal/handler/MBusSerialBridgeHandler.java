/*
 * Copyright (C) 2023-2023 ConnectorIO Sp. z o.o.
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
package org.connectorio.addons.binding.mbus.internal.handler;

import org.connectorio.addons.binding.mbus.config.SerialBridgeConfig;
import org.connectorio.addons.binding.mbus.internal.discovery.DiscoveryCoordinator;
import org.connectorio.addons.io.transport.mbus.OpenHABSerialTransport;
import org.connectorio.addons.io.transport.mbus.SerialSettingsMapper;
import org.connectorio.pdk.mbus.transport.MBusTransport;
import org.connectorio.pdk.mbus.transport.SerialMBusTransport;
import org.openhab.core.io.transport.serial.SerialPortManager;
import org.openhab.core.thing.Bridge;

public class MBusSerialBridgeHandler extends MBusBridgeBaseHandler<SerialBridgeConfig> implements MBusBridgeHandler<SerialBridgeConfig> {

  private final SerialPortManager serialPortManager;

  public MBusSerialBridgeHandler(Bridge bridge, SerialPortManager serialPortManager, DiscoveryCoordinator discoveryCoordinator) {
    super(bridge, discoveryCoordinator);
    this.serialPortManager = serialPortManager;
  }

  @Override
  protected MBusTransport createTransport() {
    SerialBridgeConfig config = getConfigAs(SerialBridgeConfig.class);
    if (config.serialPort == null || config.serialPort.trim().isEmpty()) {
      throw new IllegalArgumentException("Serial port must be set");
    }
    OpenHABSerialTransport port = new OpenHABSerialTransport(serialPortManager, config.serialPort.trim());
    return new SerialMBusTransport(port, port, SerialSettingsMapper.map(config, SerialMBusTransport.DEFAULT_SETTINGS));
  }

  @Override
  public Long getRefreshInterval() {
    return 0L;
  }

}
