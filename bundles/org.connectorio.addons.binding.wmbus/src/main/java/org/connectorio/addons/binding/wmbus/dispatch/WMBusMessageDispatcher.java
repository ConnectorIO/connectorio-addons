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

public interface WMBusMessageDispatcher {

  /**
   * Passes received telegram to listeners. Telegram is valid only during the call.
   */
  void dispatch(MBusTelegram telegram);

  /**
   * Informs listeners about message which could not be decoded, for example due to missing encryption key.
   */
  void reject(MBusResult result, MBusAddress sender);

  void attach(WMBusMessageListener listener);

  void detach(WMBusMessageListener listener);

}
