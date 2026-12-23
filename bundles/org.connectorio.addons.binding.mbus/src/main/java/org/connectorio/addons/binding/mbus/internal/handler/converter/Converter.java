package org.connectorio.addons.binding.mbus.internal.handler.converter;

import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.openhab.core.types.State;

public interface Converter {

  /**
   * Converts record to a state. Records are reused by M-Bus master, so conversion must take place within handler call.
   */
  State toState(MBusRecord record);

}
