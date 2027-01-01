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

import org.connectorio.pdk.mbus.protocol.MBusDeviceType;

/**
 * Device types as used in thing configurations. Names are kept from earlier versions of bindings, so existing
 * configurations remain valid.
 */
public enum DeviceTypeOption {

  OTHER(MBusDeviceType.OTHER),
  OIL_METER(MBusDeviceType.OIL),
  ELECTRICITY_METER(MBusDeviceType.ELECTRICITY),
  GAS_METER(MBusDeviceType.GAS),
  HEAT_METER(MBusDeviceType.HEAT),
  STEAM_METER(MBusDeviceType.STEAM),
  WARM_WATER_METER(MBusDeviceType.WARM_WATER),
  WATER_METER(MBusDeviceType.WATER),
  HEAT_COST_ALLOCATOR(MBusDeviceType.HEAT_COST_ALLOCATOR),
  COMPRESSED_AIR(MBusDeviceType.COMPRESSED_AIR),
  COOLING_METER_OUTLET(MBusDeviceType.COOLING_OUTLET),
  COOLING_METER_INLET(MBusDeviceType.COOLING_INLET),
  HEAT_METER_INLET(MBusDeviceType.HEAT_INLET),
  HEAT_COOLING_METER(MBusDeviceType.HEAT_COOLING),
  BUS_SYSTEM_COMPONENT(MBusDeviceType.BUS_SYSTEM_COMPONENT),
  UNKNOWN(MBusDeviceType.UNKNOWN),
  CALORIFIC_VALUE(MBusDeviceType.CALORIFIC_VALUE),
  HOT_WATER_METER(MBusDeviceType.HOT_WATER),
  COLD_WATER_METER(MBusDeviceType.COLD_WATER),
  DUAL_REGISTER_WATER_METER(MBusDeviceType.DUAL_REGISTER_WATER),
  PRESSURE_METER(MBusDeviceType.PRESSURE),
  AD_CONVERTER(MBusDeviceType.AD_CONVERTER),
  SMOKE_DETECTOR(MBusDeviceType.SMOKE_DETECTOR),
  ROOM_SENSOR_TEMP_HUM(MBusDeviceType.ROOM_SENSOR),
  GAS_DETECTOR(MBusDeviceType.GAS_DETECTOR),
  BREAKER_ELEC(MBusDeviceType.BREAKER),
  VALVE_GAS_OR_WATER(MBusDeviceType.VALVE),
  CUSTOMER_UNIT_DISPLAY_DEVICE(MBusDeviceType.CUSTOMER_UNIT),
  WASTE_WATER_METER(MBusDeviceType.WASTE_WATER),
  GARBAGE(MBusDeviceType.GARBAGE),
  CARBON_DIOXIDE(MBusDeviceType.CARBON_DIOXIDE),
  COM_CONTROLLER(MBusDeviceType.COMMUNICATION_CONTROLLER),
  UNIDIRECTION_REPEATER(MBusDeviceType.UNIDIRECTIONAL_REPEATER),
  BIDIRECTION_REPEATER(MBusDeviceType.BIDIRECTIONAL_REPEATER),
  RADIO_CONVERTER_SYSTEM_SIDE(MBusDeviceType.RADIO_CONVERTER_SYSTEM_SIDE),
  RADIO_CONVERTER_METER_SIDE(MBusDeviceType.RADIO_CONVERTER_METER_SIDE);

  private final MBusDeviceType type;

  DeviceTypeOption(MBusDeviceType type) {
    this.type = type;
  }

  public MBusDeviceType getType() {
    return type;
  }

  public int getCode() {
    return type.getValue();
  }

  public static DeviceTypeOption of(MBusDeviceType type) {
    for (DeviceTypeOption option : values()) {
      if (option.type == type) {
        return option;
      }
    }
    return UNKNOWN;
  }

}
