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
package org.connectorio.addons.binding.wmbus.internal.config;

import org.connectorio.addons.binding.config.Configuration;
import org.connectorio.pdk.mbus.wireless.WMBusFrameFormat;
import org.connectorio.pdk.mbus.wireless.WMBusMode;

public class BridgeConfig implements Configuration {

  public Receiver manufacturer;
  public WMBusMode mode;

  // settings of plain receivers
  public WMBusFrameFormat frameFormat;
  public int trailingBytes;
  public String initialization;

  public boolean discoverDevices = true;
  public int discoveryTimeToLive = -1;

}
