package org.connectorio.addons.binding.mbus.config;

import org.connectorio.addons.binding.config.PollingConfiguration;
import org.connectorio.addons.io.transport.mbus.data.Addresses;
import org.connectorio.addons.io.transport.mbus.data.DeviceTypeOption;
import org.connectorio.pdk.mbus.MBusAddress;

public class DeviceConfig extends PollingConfiguration {

  // primary address
  public Integer address;

  public Integer serialNumber;
  public String manufacturerId;
  public Integer version;
  public DeviceTypeOption deviceType;

  public boolean discoverChannels = true;

  public MBusAddress getSecondaryAddress() {
    if (serialNumber == null || manufacturerId == null || version == null || deviceType == null) {
      return null;
    }
    return Addresses.address(serialNumber, manufacturerId.trim().toUpperCase(), version, deviceType);
  }

}
