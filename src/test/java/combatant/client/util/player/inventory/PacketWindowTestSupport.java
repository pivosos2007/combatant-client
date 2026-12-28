package combatant.client.util.player.inventory;

/** Supplies the simulated player's use state when no Minecraft client exists. */
public final class PacketWindowTestSupport {
    private PacketWindowTestSupport() {}

    public static boolean actionAllowed(InventoryActionKind kind, boolean usingItem) {
        return PacketWindow.INSTANCE.actionAllowed(kind, usingItem);
    }
}
