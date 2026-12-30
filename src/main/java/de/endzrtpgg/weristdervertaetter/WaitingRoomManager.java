package de.endzrtpgg.weristdervertaetter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class WaitingRoomManager implements Listener {

    private static final String COLOR_MENU_TITLE = ChatColor.DARK_AQUA + "Choose your color";
    private static final DyeColor[] COLORS = {
            DyeColor.RED, DyeColor.BLUE, DyeColor.GREEN, DyeColor.PINK,
            DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.BLACK, DyeColor.WHITE,
            DyeColor.PURPLE, DyeColor.BROWN, DyeColor.CYAN, DyeColor.LIGHT_GRAY,
            DyeColor.GRAY, DyeColor.LIGHT_BLUE, DyeColor.LIME, DyeColor.MAGENTA
    };

    private final JavaPlugin plugin;
    private final NamespacedKey selectorKey;
    private final NamespacedKey mapKey;
    private final Map<UUID, DyeColor> playerColors = new HashMap<>();
    private final Set<UUID> waitingPlayers = new HashSet<>();

    public WaitingRoomManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.selectorKey = new NamespacedKey(plugin, "color_selector");
        this.mapKey = new NamespacedKey(plugin, "map_hand_item");
    }

    public boolean join(Player player, org.bukkit.Location spawn) {
        waitingPlayers.add(player.getUniqueId());
        DyeColor color = playerColors.get(player.getUniqueId());
        if (color == null || isTakenByOther(color, player.getUniqueId())) {
            color = randomAvailableColor(player.getUniqueId());
        }
        if (color == null) {
            waitingPlayers.remove(player.getUniqueId());
            player.sendMessage(ChatColor.RED + "Alle 16 Farben sind bereits vergeben. Bitte versuche es später erneut.");
            return false;
        }

        playerColors.put(player.getUniqueId(), color);
        player.teleport(spawn);
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);
        applyChestplate(player, color);
        player.getInventory().setItem(0, createColorSelector());
        player.getInventory().setItemInOffHand(createMapItem());
        player.updateInventory();
        player.sendMessage(ChatColor.GREEN + "Du bist der Lobby beigetreten. Deine Farbe: " + colorName(color) + ".");
        return true;
    }

    public void leave(Player player) {
        waitingPlayers.remove(player.getUniqueId());
        playerColors.remove(player.getUniqueId());
    }

    /** Keeps the selected lobby color but removes lobby inventory restrictions during a round. */
    public void beginGame(Player player) {
        waitingPlayers.remove(player.getUniqueId());
    }

    private boolean isTakenByOther(DyeColor color, UUID playerId) {
        return playerColors.entrySet().stream()
                .anyMatch(entry -> !entry.getKey().equals(playerId)
                        && waitingPlayers.contains(entry.getKey())
                        && entry.getValue() == color);
    }

    private DyeColor randomAvailableColor(UUID playerId) {
        List<DyeColor> available = new ArrayList<>();
        for (DyeColor color : COLORS) {
            if (!isTakenByOther(color, playerId)) {
                available.add(color);
            }
        }
        if (available.isEmpty()) {
            return null;
        }
        return available.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(available.size()));
    }

    private ItemStack createColorSelector() {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.YELLOW + "Choose your color");
        meta.setLore(List.of(ChatColor.GRAY + "Right-click to choose one of 16 colors."));
        meta.getPersistentDataContainer().set(selectorKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createMapItem() {
        ItemStack item = new ItemStack(Material.FILLED_MAP);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "Among Us Map");
        meta.setLore(List.of(ChatColor.GRAY + "Lobby map item"));
        meta.getPersistentDataContainer().set(mapKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private void applyChestplate(Player player, DyeColor color) {
        ItemStack chestplate = new ItemStack(Material.LEATHER_CHESTPLATE);
        LeatherArmorMeta meta = (LeatherArmorMeta) chestplate.getItemMeta();
        meta.setColor(color.getColor());
        meta.setDisplayName(colorName(color) + ChatColor.RESET + " Crewmate");
        chestplate.setItemMeta(meta);
        player.getInventory().setHelmet(null);
        player.getInventory().setChestplate(chestplate);
        player.getInventory().setLeggings(null);
        player.getInventory().setBoots(null);
    }

    private void openColorMenu(Player player) {
        ColorMenuHolder holder = new ColorMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, 18, COLOR_MENU_TITLE);
        holder.setInventory(inventory);

        for (int slot = 0; slot < COLORS.length; slot++) {
            DyeColor color = COLORS[slot];
            ItemStack item = new ItemStack(woolFor(color));
            ItemMeta meta = item.getItemMeta();
            boolean taken = isTakenByOther(color, player.getUniqueId());
            meta.setDisplayName((taken ? ChatColor.RED : ChatColor.GREEN) + colorName(color));
            List<String> lore = new ArrayList<>();
            lore.add(taken ? ChatColor.RED + "Already taken" : ChatColor.YELLOW + "Click to select");
            if (playerColors.get(player.getUniqueId()) == color) {
                lore.add(ChatColor.AQUA + "Your current color");
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
            holder.colorsBySlot.put(slot, color);
        }
        player.openInventory(inventory);
    }

    private Material woolFor(DyeColor color) {
        return Material.valueOf(color.name() + "_WOOL");
    }

    private String colorName(DyeColor color) {
        String[] parts = color.name().toLowerCase().split("_");
        StringBuilder name = new StringBuilder();
        for (String part : parts) {
            if (!name.isEmpty()) name.append(' ');
            name.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return name.toString();
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!waitingPlayers.contains(player.getUniqueId())) return;
        ItemStack item = event.getItem();
        if (isArmor(item)) {
            event.setCancelled(true);
            return;
        }
        if (item == null || !item.hasItemMeta()) return;
        if (item.getItemMeta().getPersistentDataContainer().has(selectorKey, PersistentDataType.BYTE)) {
            event.setCancelled(true);
            openColorMenu(player);
        }
    }

    @EventHandler
    public void onColorMenuClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof ColorMenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || !waitingPlayers.contains(player.getUniqueId())) return;

        DyeColor selected = holder.colorsBySlot.get(event.getRawSlot());
        if (selected == null) return;
        if (isTakenByOther(selected, player.getUniqueId())) {
            player.sendMessage(ChatColor.RED + "Diese Farbe ist bereits vergeben.");
            return;
        }

        playerColors.put(player.getUniqueId(), selected);
        applyChestplate(player, selected);
        player.sendMessage(ChatColor.GREEN + "Du hast " + colorName(selected) + " gewählt.");
        player.closeInventory();
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)
                || !waitingPlayers.contains(player.getUniqueId())
                || event.getInventory().getHolder(false) instanceof ColorMenuHolder) return;

        // Lock hotbar slot 1 (index 0), offhand, and all armor slots.
        if ((event.getRawSlot() == 0 && event.getClickedInventory() == player.getInventory())
                || (event.getClickedInventory() == player.getInventory() && event.getSlot() == 40)
                || (event.getHotbarButton() == 0 && event.getClick().name().contains("HOTBAR"))) {
            event.setCancelled(true);
            return;
        }
        if (event.getClick().name().contains("SWAP_OFFHAND")) {
            event.setCancelled(true);
            return;
        }
        if (event.getSlotType() == org.bukkit.event.inventory.InventoryType.SlotType.ARMOR
                || isArmor(event.getCurrentItem()) || isArmor(event.getCursor())) {
            event.setCancelled(true);
            return;
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)
                || !waitingPlayers.contains(player.getUniqueId())) return;
        if (event.getRawSlots().contains(0) || event.getRawSlots().contains(40)
                || event.getRawSlots().stream().anyMatch(slot -> slot >= event.getView().getTopInventory().getSize()
                    && event.getView().getSlotType(slot) == org.bukkit.event.inventory.InventoryType.SlotType.ARMOR)
                || isArmor(event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    private boolean isArmor(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        String name = item.getType().name();
        return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")
                || name.equals("ELYTRA");
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (!waitingPlayers.contains(event.getPlayer().getUniqueId())) return;
        ItemStack item = event.getItemDrop().getItemStack();
        if (item.hasItemMeta()
                && (item.getItemMeta().getPersistentDataContainer().has(selectorKey, PersistentDataType.BYTE)
                || item.getItemMeta().getPersistentDataContainer().has(mapKey, PersistentDataType.BYTE))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (waitingPlayers.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        leave(event.getPlayer());
    }

    private static final class ColorMenuHolder implements InventoryHolder {
        private Inventory inventory;
        private final Map<Integer, DyeColor> colorsBySlot = new HashMap<>();

        void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
