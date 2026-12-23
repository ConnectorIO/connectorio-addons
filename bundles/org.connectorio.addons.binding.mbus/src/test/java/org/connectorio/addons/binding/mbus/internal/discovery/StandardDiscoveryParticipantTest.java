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
package org.connectorio.addons.binding.mbus.internal.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.connectorio.addons.binding.mbus.internal.handler.source.MemoryTransport.longFrame;

import java.util.ArrayList;
import java.util.List;
import org.connectorio.addons.binding.mbus.MBusBindingConstants;
import org.connectorio.addons.binding.mbus.internal.handler.source.MemoryTransport;
import org.connectorio.pdk.mbus.security.MBusKeyStore;
import org.connectorio.pdk.mbus.wired.MBusMaster;
import org.junit.jupiter.api.Test;
import org.openhab.core.config.discovery.DiscoveryResult;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingUID;

class StandardDiscoveryParticipantTest {

  @Test
  void discoversDeviceFromTelegram() throws Exception {
    String response = longFrame("0805" + "72" + "78563412" + "2D2C" + "1B" + "16" + "01" + "00" + "0000" + "041339300000");
    MemoryTransport transport = new MemoryTransport(request -> request.equals("1040054516") ? "E5" : response);
    ThingUID bridgeUID = new ThingUID(MBusBindingConstants.SERIAL_BRIDGE_TYPE, "bridge");
    List<DiscoveryResult> results = new ArrayList<>();

    try (MBusMaster master = new MBusMaster(transport, new MBusKeyStore()).setResponseTimeout(50)) {
      master.open();
      master.read(5, telegram -> new StandardDiscoveryParticipant().discover(bridgeUID, 60, telegram).ifPresent(results::add));
    }

    assertThat(results).hasSize(1);
    DiscoveryResult result = results.get(0);
    assertThat(result.getThingUID()).isEqualTo(new ThingUID(MBusBindingConstants.DEVICE_THING_TYPE, bridgeUID, "12345678"));
    assertThat(result.getProperties())
      .containsEntry(Thing.PROPERTY_SERIAL_NUMBER, "12345678")
      .containsEntry("manufacturerId", "KAM")
      .containsEntry("version", 0x1B)
      .containsEntry("deviceType", "COLD_WATER_METER");
  }

}
