package org.connectorio.addons.binding.mbus.internal.handler.converter;

import org.connectorio.addons.io.transport.mbus.data.RecordStates;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.types.State;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;

@Component(service = Converter.class)
public class DataRecordConverter implements Converter {

  private final TimeZoneProvider timeZoneProvider;

  @Activate
  public DataRecordConverter(@Reference TimeZoneProvider timeZoneProvider) {
    this.timeZoneProvider = timeZoneProvider;
  }

  @Override
  public State toState(MBusRecord record) {
    return RecordStates.toState(record, timeZoneProvider.getTimeZone());
  }

}
