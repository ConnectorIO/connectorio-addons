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
package org.connectorio.addons.binding.mbus.internal.handler.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.connectorio.addons.binding.mbus.internal.handler.source.MemoryTransport.longFrame;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.connectorio.addons.binding.mbus.config.DeviceConfig;
import org.connectorio.addons.binding.mbus.internal.handler.converter.Converter;
import org.connectorio.addons.binding.mbus.internal.handler.converter.DataRecordConverter;
import org.connectorio.addons.io.transport.mbus.data.DeviceTypeOption;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.connectorio.pdk.mbus.security.MBusKeyStore;
import org.connectorio.pdk.mbus.wired.MBusMaster;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.types.State;

class MBusSamplerTest {

  static final String HEADER = "72" + "78563412" + "2D2C" + "1B" + "16" + "01" + "00" + "0000";
  static final String RESPONSE = longFrame("0805" + HEADER + "041339300000" + "0A5A5602");

  final Converter converter = new DataRecordConverter(() -> ZoneOffset.UTC);
  final List<String> written = new ArrayList<>();
  MBusMaster master;

  @AfterEach
  void tearDown() throws Exception {
    if (master != null) {
      master.close();
    }
  }

  @Test
  void readsPrimaryAddressAndUpdatesMappedChannels() throws Exception {
    master = master(request -> {
      switch (request) {
        case "1040054516":
          return "E5";
        case "107B058016":
        case "105B056016":
          return RESPONSE;
        default:
          return null;
      }
    });

    Map<String, State> states = new HashMap<>();
    List<MBusTelegram> telegrams = new ArrayList<>();
    MBusSampler sampler = new MBusPrimaryAddressSampler(master, 5, callbacks(states), telegram -> telegrams.add(telegram.copy()));

    CompletableFuture<MBusResult> result = sampler.fetch();
    assertThat(result).isCompletedWithValue(MBusResult.OK);
    assertThat(states).containsOnlyKeys("volume");
    assertThat(states.get("volume")).isEqualTo(new QuantityType<>("12.345 m³"));
    assertThat(telegrams).hasSize(1);
  }

  @Test
  void readsSecondaryAddress() throws Exception {
    master = master(request -> {
      if (request.startsWith("680B0B6853FD52")) {
        return "E5";
      }
      return request.equals("107BFD7816") || request.equals("105BFD5816") ? RESPONSE : null;
    });

    DeviceConfig config = new DeviceConfig();
    config.serialNumber = 12345678;
    config.manufacturerId = "kam";
    config.version = 0x1B;
    config.deviceType = DeviceTypeOption.COLD_WATER_METER;

    Map<String, State> states = new HashMap<>();
    MBusSampler sampler = new MBusSecondaryAddressSampler(master, config.getSecondaryAddress(), callbacks(states));
    assertThat(sampler.fetch()).isCompletedWithValue(MBusResult.OK);
    assertThat(states.get("volume")).isEqualTo(new QuantityType<>("12.345 m³"));
    assertThat(written.get(0)).isEqualTo(longFrame("53FD52" + "78563412" + "2D2C" + "1B" + "16"));
  }

  @Test
  void failsWhenMeterDoesNotAnswer() throws Exception {
    master = master(request -> null);
    MBusSampler sampler = new MBusPrimaryAddressSampler(master, 7, callbacks(new HashMap<>()));
    assertThat(sampler.fetch()).isCompletedExceptionally();
  }

  private MBusMaster master(java.util.function.Function<String, String> meter) throws Exception {
    MemoryTransport transport = new MemoryTransport(request -> {
      written.add(request);
      return meter.apply(request);
    });
    MBusMaster master = new MBusMaster(transport, new MBusKeyStore()).setResponseTimeout(50).setRetries(0);
    master.open();
    return master;
  }

  private Map<ChannelKey, Consumer<MBusRecord>> callbacks(Map<String, State> states) {
    Map<ChannelKey, Consumer<MBusRecord>> callbacks = new HashMap<>();
    callbacks.put(new ChannelKey("04", "13"), new MBusRecordCallback(converter, state -> states.put("volume", state)));
    // unknown record, never received
    callbacks.put(new ChannelKey("04", "FD17"), new MBusRecordCallback(converter, state -> states.put("errors", state)));
    return callbacks;
  }

}
