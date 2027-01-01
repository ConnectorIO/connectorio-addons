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
package org.connectorio.addons.io.transport.mbus.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.connectorio.addons.io.transport.mbus.MemoryTransport.longFrame;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.connectorio.addons.io.transport.mbus.MemoryTransport;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.connectorio.pdk.mbus.security.MBusKeyStore;
import org.connectorio.pdk.mbus.wired.MBusMaster;
import org.junit.jupiter.api.Test;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.unit.SIUnits;
import org.openhab.core.types.State;
import org.openhab.core.util.HexUtils;

class RecordHeaderTest {

  // CI field, identification number 12345678, manufacturer KAM, version, device type, access number, status, signature
  static final String HEADER = "72" + "78563412" + "2D2C" + "1B" + "04" + "01" + "00" + "0000";
  // volume 12.345 m3 (VIF 13), flow temperature 25.6 C (BCD, VIF 5A), maximum volume in storage 2 (DIF 94 DIFE 01)
  static final String RESPONSE = longFrame("0805" + HEADER + "041339300000" + "0A5A5602" + "94011310270000");

  @Test
  void splitsHeaderBytes() {
    assertThat(RecordHeader.dibLength(new byte[] {0x04, 0x13})).isEqualTo(1);
    assertThat(RecordHeader.dibLength(new byte[] {(byte) 0x84, 0x10, 0x13})).isEqualTo(2);
    assertThat(RecordHeader.dibLength(new byte[] {(byte) 0x8C, (byte) 0x80, 0x10, (byte) 0xFB, 0x0D})).isEqualTo(3);
    assertThat(RecordHeader.dibLength(new byte[] {0x0F})).isEqualTo(1);
    assertThat(RecordHeader.dibLength(new byte[0])).isEqualTo(0);
  }

  @Test
  void splitsHeaderOfDecodedRecords() throws Exception {
    Map<String, State> records = readout();

    assertThat(records).containsOnlyKeys("04_13", "0A_5A", "9401_13");
    assertThat(records.get("04_13")).isEqualTo(new QuantityType<>("12.345 m³"));
    assertThat(((QuantityType<?>) records.get("0A_5A")).toUnit(SIUnits.CELSIUS).doubleValue()).isEqualTo(25.6);
    assertThat(records.get("9401_13")).isEqualTo(new QuantityType<>("10.000 m³"));
  }

  static Map<String, State> readout() throws Exception {
    MemoryTransport transport = new MemoryTransport(request -> {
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
    Map<String, State> records = new LinkedHashMap<>();
    List<String> names = new ArrayList<>();
    try (MBusMaster master = new MBusMaster(transport, new MBusKeyStore()).setResponseTimeout(50)) {
      master.open();
      MBusResult result = master.read(5, telegram -> {
        for (int index = 0; index < telegram.getRecords().size(); index++) {
          MBusRecord record = telegram.getRecords().get(index);
          names.add(RecordLabels.label(record));
          records.put(HexUtils.bytesToHex(RecordHeader.dib(record)) + "_" + HexUtils.bytesToHex(RecordHeader.vib(record)),
            RecordStates.toState(record, ZoneOffset.UTC));
        }
      });
      assertThat(result).isEqualTo(MBusResult.OK);
    }
    assertThat(names).containsExactly("Present volume", "Present flow temperature", "Maximum volume storage 2");
    return records;
  }

}
