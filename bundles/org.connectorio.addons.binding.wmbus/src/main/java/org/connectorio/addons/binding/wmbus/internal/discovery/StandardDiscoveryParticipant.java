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
package org.connectorio.addons.binding.wmbus.internal.discovery;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.connectorio.addons.binding.wmbus.WMBusBindingConstants;
import org.connectorio.addons.binding.wmbus.discovery.WMBusDiscoveryParticipant;
import org.connectorio.addons.io.transport.mbus.data.Addresses;
import org.connectorio.addons.io.transport.mbus.data.DeviceTypeOption;
import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.openhab.core.config.discovery.DiscoveryResult;
import org.openhab.core.config.discovery.DiscoveryResultBuilder;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingTypeUID;
import org.openhab.core.thing.ThingUID;
import org.osgi.framework.Constants;
import org.osgi.service.component.annotations.Component;

@Component(property = {
  Constants.SERVICE_RANKING + "=0"
}, service = WMBusDiscoveryParticipant.class)
public class StandardDiscoveryParticipant implements WMBusDiscoveryParticipant {

  @Override
  public Optional<DiscoveryResult> discover(ThingUID bridgeUID, long timeToLive, MBusAddress address, MBusTelegram telegram) {
    long serialNumber = Addresses.serialNumber(address);
    if (serialNumber < 0) {
      return Optional.empty();
    }
    DeviceTypeOption deviceType = DeviceTypeOption.of(address.getDeviceType());

    // We did not find a thing type for this device, so let's treat it as a generic one
    String label = "Wireless M-Bus device " + deviceType.name().toLowerCase().replace("_", " ") +
      " #" + serialNumber + " (" + deviceType + ")";

    Map<String, Object> properties = new HashMap<>();
    properties.put(Thing.PROPERTY_VENDOR, address.getManufacturer());
    properties.put(Thing.PROPERTY_HARDWARE_VERSION, String.valueOf(address.getVersion()));
    properties.put(Thing.PROPERTY_SERIAL_NUMBER, String.valueOf(serialNumber));
    properties.put("version", address.getVersion());
    properties.put("deviceType", deviceType.name());
    properties.put("manufacturerId", address.getManufacturer());
    ThingTypeUID typeUID = WMBusBindingConstants.DEVICE_THING_TYPE;

    if (telegram == null) {
      // content could not be decoded without a key
      properties.put(WMBusBindingConstants.THING_PROPERTY_ENCRYPTED, true);
    }

    ThingUID thingUID = new ThingUID(typeUID, bridgeUID, String.valueOf(serialNumber));
    return Optional.of(DiscoveryResultBuilder.create(thingUID)
      .withRepresentationProperty(Thing.PROPERTY_SERIAL_NUMBER)
      .withThingType(typeUID)
      .withProperties(properties)
      .withLabel(label)
      .withBridge(bridgeUID)
      .withTTL(timeToLive)
      .build()
    );
  }

}
