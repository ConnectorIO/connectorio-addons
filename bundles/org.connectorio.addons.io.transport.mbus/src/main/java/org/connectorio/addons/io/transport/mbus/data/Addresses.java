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

import org.connectorio.pdk.mbus.MBusAddress;

/**
 * Conversions between serial numbers configured as decimal numbers and BCD encoded identification numbers of M-Bus.
 */
public final class Addresses {

  private Addresses() {
  }

  public static MBusAddress address(long serialNumber, String manufacturer, int version, DeviceTypeOption deviceType) {
    return new MBusAddress(bcd(serialNumber), manufacturer, version, deviceType.getCode());
  }

  /**
   * @return identification number as 8 digits, the format expected by key store of PDK.
   */
  public static String identification(long serialNumber) {
    return String.format("%08d", serialNumber);
  }

  public static long bcd(long serialNumber) {
    if (serialNumber < 0 || serialNumber > 99999999L) {
      throw new IllegalArgumentException("Serial number must have up to 8 digits, got " + serialNumber);
    }
    return Long.parseLong(Long.toString(serialNumber), 16);
  }

  /**
   * @return decimal serial number or -1 if identification number contains digits which are not decimal
   */
  public static long serialNumber(MBusAddress address) {
    try {
      return Long.parseLong(Long.toHexString(address.getIdentificationNumber()));
    } catch (NumberFormatException e) {
      return -1;
    }
  }

}
