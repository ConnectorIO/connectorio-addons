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

import java.math.BigDecimal;
import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.protocol.MBusDeviceType;
import org.junit.jupiter.api.Test;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.unit.Units;

class RecordStatesTest {

  @Test
  void convertsKnownUnits() {
    assertThat(RecordStates.number(BigDecimal.TEN, "Wh")).isEqualTo(new QuantityType<>(BigDecimal.TEN, Units.WATT_HOUR));
    assertThat(RecordStates.number(BigDecimal.ONE, "°C")).isInstanceOf(QuantityType.class);
    assertThat(RecordStates.number(BigDecimal.ONE, "m³/h")).isInstanceOf(QuantityType.class);
  }

  @Test
  void fallsBackToDecimal() {
    assertThat(RecordStates.number(BigDecimal.ONE, "")).isEqualTo(new DecimalType(BigDecimal.ONE));
    assertThat(RecordStates.number(BigDecimal.ONE, null)).isEqualTo(new DecimalType(BigDecimal.ONE));
    assertThat(RecordStates.number(BigDecimal.ONE, "no such unit")).isEqualTo(new DecimalType(BigDecimal.ONE));
  }

  @Test
  void mapsAddressesAndDeviceTypes() {
    MBusAddress address = Addresses.address(12345678, "KAM", 0x1B, DeviceTypeOption.COLD_WATER_METER);
    assertThat(address.toString()).isEqualTo(MBusAddress.parse("12345678.KAM.1B.16").toString());
    assertThat(Addresses.serialNumber(address)).isEqualTo(12345678);
    assertThat(Addresses.identification(1234)).isEqualTo("00001234");
    assertThat(DeviceTypeOption.of(MBusDeviceType.GAS)).isEqualTo(DeviceTypeOption.GAS_METER);
    for (DeviceTypeOption option : DeviceTypeOption.values()) {
      assertThat(DeviceTypeOption.of(option.getType())).isEqualTo(option);
    }
  }

}
