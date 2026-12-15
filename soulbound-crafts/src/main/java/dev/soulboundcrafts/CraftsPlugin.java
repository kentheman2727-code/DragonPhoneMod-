package dev.soulboundcrafts;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** One craftable Ability Core per Soulbound ability. Sneak and right-click one to bind that ability. */
public class CraftsPlugin extends JavaPlugin implements Listener {
    private record Core(String id, String title, NamedTextColor colour, String[] shape, Map<Character, Material> items) {
    }

    private final List<Core> cores = new ArrayList<>();
    private NamespacedKey tag;
    /** When each player last switched, so nobody can spam it. */
    private final Map<java.util.UUID, Long> lastSwitch = new java.util.HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        tag = new NamespacedKey(this, "core");
        cores.add(new Core("voidwalker", "Voidwalker", NamedTextColor.DARK_PURPLE, new String[]{"EOE", "OPO", "EOE"},
                Map.of('E', Material.ENDER_PEARL, 'O', Material.OBSIDIAN, 'P', Material.ENDER_EYE)));
        cores.add(new Core("phoenix", "Phoenix", NamedTextColor.GOLD, new String[]{"BMB", "PFP", "BMB"},
                Map.of('B', Material.BLAZE_ROD, 'M', Material.MAGMA_CREAM, 'P', Material.BLAZE_POWDER, 'F', Material.FIRE_CHARGE)));
        cores.add(new Core("frostborn", "Frostborn", NamedTextColor.AQUA, new String[]{"IBI", "BDB", "IBI"},
                Map.of('I', Material.PACKED_ICE, 'B', Material.BLUE_ICE, 'D', Material.DIAMOND)));
        cores.add(new Core("stormcaller", "Stormcaller", NamedTextColor.YELLOW, new String[]{"LAL", "ADA", "LAL"},
                Map.of('L', Material.LIGHTNING_ROD, 'A', Material.AMETHYST_SHARD, 'D', Material.DIAMOND)));
        cores.add(new Core("venomheart", "Venomheart", NamedTextColor.GREEN, new String[]{"SGS", "GEG", "SGS"},
                Map.of('S', Material.SPIDER_EYE, 'G', Material.SLIME_BALL, 'E', Material.EMERALD)));
        cores.add(new Core("lifebloom", "Lifebloom", NamedTextColor.LIGHT_PURPLE, new String[]{"PMP", "MAM", "PMP"},
                Map.of('P', Material.PEONY, 'M', Material.MOSS_BLOCK, 'A', Material.GOLDEN_APPLE)));
        // the two strongest abilities are much harder to make
        cores.add(new Core("infernal_dragon", "Infernal Dragon", NamedTextColor.RED, new String[]{"NBN", "SHS", "NBN"},
                Map.of('N', Material.NETHERITE_INGOT, 'B', Material.DRAGON_BREATH, 'S', Material.NETHER_STAR, 'H', Material.DRAGON_HEAD)));
        cores.add(new Core("blood_reaper", "Blood Reaper", NamedTextColor.DARK_RED, new String[]{"NWN", "TST", "NWN"},
                Map.of('N', Material.NETHERITE_INGOT, 'W', Material.WITHER_SKELETON_SKULL, 'T', Material.TOTEM_OF_UNDYING, 'S', Material.NETHER_STAR)));

        for (Core core : cores) {
            ShapedRecipe recipe = new ShapedRecipe(new NamespacedKey(this, core.id()), make(core));
            recipe.shape(core.shape());
            core.items().forEach(recipe::setIngredient);
            Bukkit.addRecipe(recipe);
        }
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (Core core : cores) Bukkit.removeRecipe(new NamespacedKey(this, core.id()));
    }

    private ItemStack make(Core core) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(core.title() + " Core", core.colour()).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Sneak and right-click to switch to this ability.", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("Swaps with your current ability. Switching has a cooldown.", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false)));
        meta.setItemModel(NamespacedKey.fromString("soulbound:" + core.id()));
        meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(tag, PersistentDataType.STRING, core.id());
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        for (Core core : cores) event.getPlayer().discoverRecipe(new NamespacedKey(this, core.id()));
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()) return;
        String id = item.getItemMeta().getPersistentDataContainer().get(tag, PersistentDataType.STRING);
        if (id == null) return;
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.isSneaking()) {
            player.sendMessage(Component.text("Sneak and right-click to bind this core.", NamedTextColor.GRAY));
            return;
        }
        String before = currentAbility(player);
        if (id.equals(before)) {
            player.sendMessage(Component.text("You already have this ability.", NamedTextColor.GRAY));
            return;
        }
        long cooldown = getConfig().getLong("switch-cooldown-seconds", 300) * 1000L;
        long now = System.currentTimeMillis();
        Long last = lastSwitch.get(player.getUniqueId());
        if (last != null && now - last < cooldown && !player.hasPermission("soulboundcrafts.bypass")) {
            long left = (cooldown - (now - last) + 999) / 1000;
            player.sendMessage(Component.text("You can switch again in " + (left / 60) + "m " + (left % 60) + "s.", NamedTextColor.RED));
            return;
        }
        lastSwitch.put(player.getUniqueId(), now);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ability set " + player.getName() + " " + id);
        player.sendMessage(Component.text("You switched to " + id.replace('_', ' ') + ".", NamedTextColor.GOLD));
        // the core you used turns into a core of the ability you had, in the same slot,
        // so you (or anyone) can switch back whenever the cooldown allows
        Core old = before == null ? null : cores.stream().filter(c -> c.id().equals(before)).findFirst().orElse(null);
        if (old != null && id.equals(currentAbility(player))) {
            player.getInventory().setItemInMainHand(make(old));
            player.sendMessage(Component.text("You now hold a " + old.title() + " Core to switch back.", NamedTextColor.GRAY));
        }
    }

    /** Asks the Soulbound plugin which ability a player has right now (lower case), or null. */
    private String currentAbility(Player player) {
        try {
            var soulbound = Bukkit.getPluginManager().getPlugin("SoulboundAbilities");
            var method = soulbound.getClass().getDeclaredMethod("abilityOf", Player.class);
            method.setAccessible(true);
            Object ability = method.invoke(soulbound, player);
            return ability == null ? null : ((Enum<?>) ability).name().toLowerCase();
        } catch (ReflectiveOperationException | RuntimeException e) {
            getLogger().warning("Could not read the player's ability: " + e);
            return null;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        sender.sendMessage(Component.text("Ability Core recipes (3x3 table):", NamedTextColor.GOLD));
        for (Core core : cores) {
            StringBuilder line = new StringBuilder(core.title() + ": ");
            core.items().forEach((letter, material) -> line.append(letter).append("=").append(material.name().toLowerCase().replace('_', ' ')).append("  "));
            line.append(String.join("/", core.shape()));
            sender.sendMessage(Component.text(line.toString(), core.colour()));
        }
        return true;
    }
}
