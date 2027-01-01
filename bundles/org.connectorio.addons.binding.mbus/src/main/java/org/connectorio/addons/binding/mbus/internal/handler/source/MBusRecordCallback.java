package org.connectorio.addons.binding.mbus.internal.handler.source;

import java.util.function.Consumer;
import org.connectorio.addons.binding.mbus.internal.handler.converter.Converter;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.openhab.core.types.State;

public class MBusRecordCallback implements Consumer<MBusRecord> {

  private final Converter converter;
  private final Consumer<State> callback;

  public MBusRecordCallback(Converter converter, Consumer<State> callback) {
    this.converter = converter;
    this.callback = callback;
  }

  @Override
  public void accept(MBusRecord record) {
    State state = converter.toState(record);
    if (state != null) {
      callback.accept(state);
    }
  }

}
