package org.connectorio.addons.binding.mbus.internal.handler.source;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.connectorio.pdk.mbus.wired.MBusMaster;

public class MBusSecondaryAddressSampler extends MBusBaseSampler {

  private final MBusAddress secondaryAddress;

  public MBusSecondaryAddressSampler(MBusMaster master, MBusAddress secondaryAddress, Map<ChannelKey, Consumer<MBusRecord>> callbacks) {
    this(master, secondaryAddress, callbacks, null);
  }

  public MBusSecondaryAddressSampler(MBusMaster master, MBusAddress secondaryAddress, Map<ChannelKey, Consumer<MBusRecord>> callbacks,
      Consumer<MBusTelegram> observer) {
    super(master, callbacks, observer);
    this.secondaryAddress = secondaryAddress;
  }

  @Override
  protected MBusResult read() throws IOException {
    return master.read(secondaryAddress, this);
  }

  @Override
  public String toString() {
    return "secondary address " + secondaryAddress;
  }

}
