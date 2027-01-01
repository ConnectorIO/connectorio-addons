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
package org.connectorio.addons.io.transport.mbus;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Objects;
import java.util.concurrent.ThreadFactory;
import org.connectorio.pdk.transport.SerialSettings;
import org.connectorio.pdk.transport.SerialTransport;
import org.connectorio.pdk.transport.TransportListener;

/**
 * Serial line exposed by a TCP gateway (ser2net and similar). Line settings are owned by the gateway, so they are only
 * remembered. Implements {@link SerialTransport} as M-Bus and receiver transports of PDK expect one.
 */
public class TcpTransport implements SerialTransport {

  private static final int READ_TIMEOUT = 100;
  private static final int CLOSE_TIMEOUT = 2000;

  private final String host;
  private final int port;
  private final int connectTimeout;
  private final ThreadFactory threadFactory;

  private SerialSettings settings = new SerialSettings(9600, 8, SerialSettings.Parity.NONE, SerialSettings.StopBits.ONE);
  private Socket socket;
  private OutputStream output;
  private Thread reader;
  private volatile boolean open;

  public TcpTransport(String host, int port, int connectTimeout) {
    this(host, port, connectTimeout, runnable -> {
      Thread thread = new Thread(runnable, "mbus-tcp-" + host + ":" + port);
      thread.setDaemon(true);
      return thread;
    });
  }

  public TcpTransport(String host, int port, int connectTimeout, ThreadFactory threadFactory) {
    this.host = Objects.requireNonNull(host, "host");
    this.port = port;
    this.connectTimeout = connectTimeout;
    this.threadFactory = Objects.requireNonNull(threadFactory, "threadFactory");
  }

  @Override
  public synchronized void open(TransportListener listener) throws IOException {
    if (socket != null) {
      throw new IOException("Connection to " + host + ":" + port + " is already open");
    }
    socket = new Socket();
    try {
      socket.connect(new InetSocketAddress(host, port), connectTimeout);
      socket.setSoTimeout(READ_TIMEOUT);
      socket.setTcpNoDelay(true);
      InputStream input = socket.getInputStream();
      output = socket.getOutputStream();
      open = true;
      reader = threadFactory.newThread(() -> read(input, listener));
      reader.start();
    } catch (IOException | RuntimeException e) {
      release();
      throw e;
    }
  }

  private void read(InputStream input, TransportListener listener) {
    byte[] data = new byte[256];
    try {
      while (open) {
        int length;
        try {
          length = input.read(data, 0, data.length);
        } catch (SocketTimeoutException e) {
          continue;
        }
        if (length < 0) {
          throw new IOException("Connection to " + host + ":" + port + " was closed by remote side");
        }
        if (length > 0) {
          listener.received(data, 0, length);
        }
      }
    } catch (IOException | RuntimeException e) {
      if (open) {
        open = false;
        listener.failed(e instanceof IOException ? (IOException) e : new IOException("Unable to read from " + host + ":" + port, e));
      }
    }
  }

  @Override
  public void write(byte[] data, int offset, int length) throws IOException {
    OutputStream target;
    synchronized (this) {
      if (!open) {
        throw new IOException("Connection to " + host + ":" + port + " is not open");
      }
      target = output;
    }
    target.write(data, offset, length);
    target.flush();
  }

  @Override
  public synchronized void configure(SerialSettings settings) {
    this.settings = settings;
  }

  @Override
  public synchronized SerialSettings getSettings() {
    return settings;
  }

  @Override
  public void setRts(boolean on) {
  }

  @Override
  public void setDtr(boolean on) {
  }

  @Override
  public boolean isOpen() {
    return open;
  }

  @Override
  public synchronized void close() {
    if (socket == null) {
      return;
    }
    open = false;
    if (reader != null && reader != Thread.currentThread()) {
      try {
        reader.join(CLOSE_TIMEOUT);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    release();
  }

  private void release() {
    open = false;
    try {
      socket.close();
    } catch (IOException e) {
      // nothing to do, socket is gone anyway
    }
    socket = null;
    output = null;
    reader = null;
  }

  @Override
  public String toString() {
    return "TcpTransport [" + host + ":" + port + "]";
  }

}
