package org.connectorio.addons.binding.mbus.internal.handler.source;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.connectorio.pdk.mbus.wired.MBusMaster;

public class MBusPrimaryAddressSampler extends MBusBaseSampler {

  private final int address;

  public MBusPrimaryAddressSampler(MBusMaster master, int address, Map<ChannelKey, Consumer<MBusRecord>> callbacks) {
    this(master, address, callbacks, null);
  }

  public MBusPrimaryAddressSampler(MBusMaster master, int address, Map<ChannelKey, Consumer<MBusRecord>> callbacks,
      Consumer<MBusTelegram> observer) {
    super(master, callbacks, observer);
    this.address = address;
  }

  @Override
  protected MBusResult read() throws IOException {
    return master.read(address, this);
  }

  @Override
  public String toString() {
    return "primary address " + address;
  }

}
