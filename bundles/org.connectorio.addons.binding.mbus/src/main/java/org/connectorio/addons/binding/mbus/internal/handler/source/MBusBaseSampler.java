package org.connectorio.addons.binding.mbus.internal.handler.source;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.connectorio.pdk.mbus.MBusHandler;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.connectorio.pdk.mbus.wired.MBusMaster;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class MBusBaseSampler implements MBusSampler, MBusHandler {

  protected final Logger logger = LoggerFactory.getLogger(getClass());
  protected final MBusMaster master;
  private final Map<ChannelKey, Consumer<MBusRecord>> callbacks;
  private final Consumer<MBusTelegram> observer;

  protected MBusBaseSampler(MBusMaster master, Map<ChannelKey, Consumer<MBusRecord>> callbacks, Consumer<MBusTelegram> observer) {
    this.master = master;
    this.callbacks = callbacks;
    this.observer = observer;
  }

  @Override
  public final CompletableFuture<MBusResult> fetch() {
    try {
      MBusResult result = read();
      if (result != MBusResult.OK) {
        logger.debug("Readout of meter {} completed with {}", this, result);
        return CompletableFuture.failedFuture(new IOException("Readout of meter " + this + " failed: " + result));
      }
      return CompletableFuture.completedFuture(result);
    } catch (IOException e) {
      logger.debug("Failure while reading out meter {}", this, e);
      return CompletableFuture.failedFuture(e);
    }
  }

  protected abstract MBusResult read() throws IOException;

  @Override
  public void onTelegram(MBusTelegram telegram) {
    for (int index = 0; index < telegram.getRecords().size(); index++) {
      MBusRecord record = telegram.getRecords().get(index);
      Consumer<MBusRecord> consumer = callbacks.get(ChannelKey.of(record));
      if (consumer != null) {
        consumer.accept(record);
      }
    }
    if (observer != null) {
      observer.accept(telegram);
    }
  }

}
