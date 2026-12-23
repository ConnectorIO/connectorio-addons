package org.connectorio.addons.binding.mbus.internal.handler.source;

import java.util.concurrent.CompletableFuture;
import org.connectorio.addons.binding.source.sampling.Sampler;
import org.connectorio.pdk.mbus.MBusResult;

public interface MBusSampler extends Sampler {

  @Override
  CompletableFuture<MBusResult> fetch();

}
