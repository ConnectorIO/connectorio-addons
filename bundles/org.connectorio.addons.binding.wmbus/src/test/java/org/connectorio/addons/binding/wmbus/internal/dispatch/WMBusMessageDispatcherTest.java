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
package org.connectorio.addons.binding.wmbus.internal.dispatch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.connectorio.addons.binding.wmbus.WMBusBindingConstants;
import org.connectorio.addons.binding.wmbus.dispatch.WMBusMessageListener;
import org.connectorio.addons.binding.wmbus.internal.discovery.StandardDiscoveryParticipant;
import org.connectorio.addons.binding.wmbus.internal.handler.ChannelKey;
import org.connectorio.addons.io.transport.mbus.data.Addresses;
import org.connectorio.addons.io.transport.mbus.data.DeviceTypeOption;
import org.connectorio.addons.io.transport.mbus.data.RecordStates;
import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.MBusHandler;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.connectorio.pdk.mbus.security.MBusKeyStore;
import org.connectorio.pdk.mbus.wireless.WMBusFrameFormat;
import org.connectorio.pdk.mbus.wireless.WMBusReceiver;
import org.connectorio.pdk.transport.Transport;
import org.connectorio.pdk.transport.TransportListener;
import org.junit.jupiter.api.Test;
import org.openhab.core.config.discovery.DiscoveryResult;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.types.State;
import org.openhab.core.util.HexUtils;

class WMBusMessageDispatcherTest {

  // Open Metering System Specification, Volume 2, Annex N.2.1: gas meter, frame format A, security profile A
  static final String FRAME = "2E4493157856341233033363" + "7A2A0020255923C95AAA26D1B2E7493BC2AD"
    + "013EC4A6F6D3529B520EDFF0EA6DEFC955B2" + "9D6D69EBF3EC8A";
  static final String KEY = "0102030405060708090A0B0C0D0E0F11";
  static final MBusAddress DEVICE = Addresses.address(12345678, "ELS", 0x33, DeviceTypeOption.GAS_METER);

  final DefaultWMBusMessageDispatcher dispatcher = new DefaultWMBusMessageDispatcher();
  final Device device = new Device(DEVICE);
  final Device all = new Device(WMBusMessageListener.WILDCARD_ADDRESS);
  final Device other = new Device(Addresses.address(87654321, "ELS", 0x33, DeviceTypeOption.GAS_METER));

  @Test
  void dispatchesDecryptedTelegram() throws Exception {
    dispatcher.attach(device);
    dispatcher.attach(all);
    dispatcher.attach(other);

    receive(new MBusKeyStore().add(Addresses.identification(12345678), KEY));

    assertThat(device.states).containsOnlyKeys("0C_14", "04_6D", "02_FD17");
    assertThat(device.states.get("0C_14")).isEqualTo(new QuantityType<>("28504.27 m³"));
    assertThat(all.states).isEqualTo(device.states);
    assertThat(other.states).isEmpty();
    assertThat(device.rejected).isEmpty();

    dispatcher.detach(device);
    device.states.clear();
    receive(new MBusKeyStore().add(Addresses.identification(12345678), KEY));
    assertThat(device.states).isEmpty();
    assertThat(all.states).isNotEmpty();
  }

  @Test
  void rejectsTelegramWithoutKey() throws Exception {
    dispatcher.attach(device);
    dispatcher.attach(all);

    receive(new MBusKeyStore());

    assertThat(device.states).isEmpty();
    assertThat(device.rejected).containsExactly(MBusResult.KEY_MISSING);
    assertThat(all.rejected).containsExactly(MBusResult.KEY_MISSING);

    ThingUID bridgeUID = new ThingUID(WMBusBindingConstants.SERIAL_BRIDGE_TYPE, "bridge");
    Optional<DiscoveryResult> result = new StandardDiscoveryParticipant().discover(bridgeUID, 60, DEVICE, null);
    assertThat(result).isPresent();
    assertThat(result.get().getProperties())
      .containsEntry(WMBusBindingConstants.THING_PROPERTY_ENCRYPTED, true)
      .containsEntry("deviceType", "GAS_METER")
      .containsEntry("manufacturerId", "ELS")
      .containsEntry("version", 0x33);
  }

  private void receive(MBusKeyStore keys) throws Exception {
    TransportListener[] listener = new TransportListener[1];
    Transport transport = new Transport() {
      @Override
      public void open(TransportListener transportListener) {
        listener[0] = transportListener;
      }

      @Override
      public void write(byte[] data, int offset, int length) {
      }

      @Override
      public boolean isOpen() {
        return listener[0] != null;
      }

      @Override
      public void close() {
        listener[0] = null;
      }
    };
    MBusHandler handler = new MBusHandler() {
      @Override
      public void onTelegram(MBusTelegram telegram) {
        dispatcher.dispatch(telegram);
      }

      @Override
      public void onRejected(MBusResult result, MBusAddress sender) {
        dispatcher.reject(result, sender);
      }
    };

    try (WMBusReceiver receiver = new WMBusReceiver(transport, WMBusFrameFormat.A, 0, keys, handler)) {
      receiver.open();
      byte[] frame = HexUtils.hexToBytes(FRAME);
      listener[0].received(frame, 0, frame.length);
      receiver.poll(1000);
    }
  }

  static class Device implements WMBusMessageListener {
    final MBusAddress address;
    final Map<String, State> states = new LinkedHashMap<>();
    final List<MBusResult> rejected = new ArrayList<>();

    Device(MBusAddress address) {
      this.address = address;
    }

    @Override
    public MBusAddress getAddress() {
      return address;
    }

    @Override
    public void onMessage(MBusTelegram telegram) {
      for (int index = 0; index < telegram.getRecords().size(); index++) {
        states.put(ChannelKey.of(telegram.getRecords().get(index)).asString(),
          RecordStates.toState(telegram.getRecords().get(index), ZoneOffset.UTC));
      }
    }

    @Override
    public void onRejected(MBusResult result, MBusAddress sender) {
      rejected.add(result);
    }
  }

}
