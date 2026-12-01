# Playbook: add a network payload

Use a payload for a one-off message (an effect, a key press, a request from the client). State that the client keeps
drawing belongs elsewhere (step 5). All payloads are registered in one place.

1. **Record.** `network/ThingPayload.java`:
   ```java
   public record ThingPayload(BlockPos pos, int value) implements CustomPacketPayload {
       public static final Type<ThingPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ExampleMod.MOD_ID, "thing"));
       public static final StreamCodec<RegistryFriendlyByteBuf, ThingPayload> STREAM_CODEC = StreamCodec.composite(
               BlockPos.STREAM_CODEC, ThingPayload::pos,
               ByteBufCodecs.VAR_INT, ThingPayload::value,
               ThingPayload::new);

       @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

       public static void handle(ThingPayload payload, IPayloadContext context) {
           context.enqueueWork(() -> { /* touch the world here */ });
       }
   }
   ```
2. **Register** in a mod-bus listener for `RegisterPayloadHandlersEvent` (one class `network/ModNetwork`):
   ```java
   PayloadRegistrar registrar = event.registrar("1");
   registrar.playToClient(ThingPayload.TYPE, ThingPayload.STREAM_CODEC, ThingPayload::handle);
   ```
   `playToServer` for client to server, `playBidirectional` for both. The version string only changes on an
   incompatible change; a client and server that disagree refuse each other.
3. **Threading.** Handlers run on the network thread. Everything that touches the world, an entity or a screen goes in
   `context.enqueueWork(...)`. `IPayloadContext#player()` is the sender (server handler) or the local player (client
   handler).
   - **Server handler:** treat every field as hostile. Check the player is near the position, holds the item, has
     permission, and that numbers are in range, before acting.
   - **Client handler:** call into a class in your `client/` package (`ThingClient.show(payload)`); the payload record
     itself is common code, so it must not reference client classes.
4. **Send.** To one player: `PacketDistributor.sendToPlayer(serverPlayer, payload)`. To the players seeing a place:
   `sendToPlayersTrackingChunk(serverLevel, new ChunkPos(pos), payload)`; near a point:
   `sendToPlayersNear(level, null, x, y, z, 32.0, payload)`; to the players tracking an entity:
   `sendToPlayersTrackingEntity(entity, payload)`. Client to server: `PacketDistributor.sendToServer(payload)`.
5. **Prefer no payload.** State a block shows belongs in the block entity's update tag (`add-block-entity.md`);
   per-player state is a data attachment synced once; item state is a data component with `networkSynchronized`.
   A payload sent every tick for something that rarely changes is a bug.
6. **Test.** Call the handler's logic method directly from a GameTest with a fake player; a connection does not
   exist in a test (`add-gametest.md`). Keep the logic in a static method the handler calls so it can be tested.

## Pitfalls

- A codec that does not match the field order fails when the packet is decoded, on the receiving side, with a
  message that names the packet but not the field.
- `StreamCodec.composite` takes at most six fields in 1.21.1; for more, nest a record or write a manual codec.
- A client-side class named in the handler's signature or imports crashes a dedicated server at class load.
