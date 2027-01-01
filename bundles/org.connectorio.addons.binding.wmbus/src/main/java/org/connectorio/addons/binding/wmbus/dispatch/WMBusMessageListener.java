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
package org.connectorio.addons.binding.wmbus.dispatch;

import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;

public interface WMBusMessageListener {

  /**
   * Address which matches all devices, no meter uses it.
   */
  MBusAddress WILDCARD_ADDRESS = MBusAddress.parse("FFFFFFFF");

  MBusAddress getAddress();

  /**
   * @param telegram received telegram, valid only during the call.
   */
  void onMessage(MBusTelegram telegram);

  /**
   * @param result reason why message could not be decoded.
   * @param sender address of sender, valid only during the call.
   */
  default void onRejected(MBusResult result, MBusAddress sender) {
  }

}
