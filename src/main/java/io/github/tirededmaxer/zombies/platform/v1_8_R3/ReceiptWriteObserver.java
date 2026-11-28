package io.github.tirededmaxer.zombies.platform.v1_8_R3;

import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import io.netty.util.ReferenceCountUtil;
import java.util.Objects;

/** One connection's immediate encoder-output observer; never sends a native packet. */
public final class ReceiptWriteObserver extends ChannelOutboundHandlerAdapter {
  private volatile ChannelHandlerContext context;
  private PacketWriteReceipt armed;
  private boolean ownsPayload;

  @Override
  public void handlerAdded(ChannelHandlerContext ctx) {
    context = ctx;
  }

  public boolean expect(PacketWriteReceipt receipt) {
    return expect(receipt, true);
  }

  /** Passive witnesses never suppress or replace vanilla bytes, even when evidence fails. */
  public boolean expect(PacketWriteReceipt receipt, boolean ownsPayload) {
    Objects.requireNonNull(receipt);
    ChannelHandlerContext ctx = context;
    if (ctx == null || !ctx.executor().inEventLoop()) {
      receipt.fail(new IllegalStateException("Receipt observer unavailable/off event loop"));
      return false;
    }
    if (armed != null) {
      armed.fail(new IllegalStateException("Nested receipt output"));
      receipt.fail(new IllegalStateException("Nested receipt output"));
      armed = null;
      return false;
    }
    armed = receipt;
    this.ownsPayload = ownsPayload;
    return true;
  }

  @Override
  public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise)
      throws Exception {
    PacketWriteReceipt receipt = armed;
    boolean owned = ownsPayload;
    armed = null;
    if (receipt == null) {
      ctx.write(message, promise);
      return;
    }
    if (!(message instanceof ByteBuf)) {
      receipt.fail(new IllegalStateException("Receipt expected encoded bytes"));
      ctx.write(message, promise); // Never consume a foreign native object.
      return;
    }
    ByteBuf buffer = (ByteBuf) message;
    if (owned && receipt.state() == PacketWriteReceipt.State.DISCARDED) {
      // A discarded offer emits no frame, including an empty compression/framing output.
      ReferenceCountUtil.release(message);
      promise.trySuccess();
      return;
    }
    byte[] bytes = new byte[buffer.readableBytes()];
    buffer.getBytes(buffer.readerIndex(), bytes);
    if (!receipt.observed(bytes)) {
      if (!owned) {
        ctx.write(message, promise);
        return;
      }
      ReferenceCountUtil.release(message);
      promise.tryFailure(new IllegalStateException("Receipt payload refused"));
      return;
    }
    // Fixed Netty4.0 has no unvoid(). Use a real promise and propagate its outcome to the caller.
    ChannelPromise observable = ctx.newPromise();
    observable.addListener(
        future -> {
          receipt.written(future.isSuccess(), future.cause());
          if (future.isSuccess()) promise.trySuccess();
          else promise.tryFailure(future.cause());
        });
    try {
      ctx.write(message, observable);
    } catch (Exception failure) {
      receipt.fail(failure);
      throw failure;
    }
  }

  @Override
  public void handlerRemoved(ChannelHandlerContext ctx) {
    if (armed != null) armed.fail(new IllegalStateException("Receipt observer removed"));
    armed = null;
    context = null;
  }
}
