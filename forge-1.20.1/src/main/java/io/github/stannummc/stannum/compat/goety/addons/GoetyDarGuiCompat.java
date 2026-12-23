package io.github.stannummc.stannum.compat.goety.addons;

import com.Polarice3.Goety.common.blocks.entities.DarkAltarBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.PedestalBlockEntity;
import com.Polarice3.Goety.common.ritual.Ritual;
import com.luoyanyuchen.goetydargui.ritual.DarkAltarMenu;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.CuriosCapability;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Optimizations for {@code goetydargui} ({@code 1.0.1}):
 * <ol>
 *   <li>Bakes {@code DarkAltarScreen}'s ~1,450 procedural {@code GuiGraphics.fill} calls into one
 *       {@code 256x256} {@link DynamicTexture} drawn in a single {@code blit}.</li>
 *   <li>Replaces {@code (2R+1)^3 = 4,913} per-block {@code Level.getBlockEntity} probes with loaded
 *       chunk {@code LevelChunk.getBlockEntities().values()} iteration, preserving exact upstream
 *       {@code (atan2(dz, dx), dx, dy, dz)} tie-breaking order.</li>
 *   <li>Pre-resolves wireless RS terminal {@link Item}s once so Curios and player inventory are
 *       scanned in a single pass instead of up to {@code 7x} per ingredient.</li>
 * </ol>
 */
public final class GoetyDarGuiCompat {
    private static final int SCREEN_W = 176;
    private static final int SCREEN_H = 216;
    private static final int TEX_SIZE = 256;

    private static final String[] WIRELESS_TERMINAL_IDS = {
            "refinedstorageaddons:creative_wireless_crafting_grid",
            "refinedstorage:creative_wireless_grid",
            "refinedstorage:creative_wireless_crafting_monitor",
            "refinedstorage:creative_wireless_fluid_grid",
            "refinedstorage:wireless_grid",
            "refinedstorage:wireless_crafting_monitor",
            "refinedstorage:wireless_fluid_grid"
    };

    private static ResourceLocation bakedBgId;
    private static DynamicTexture bakedTexture;
    private static boolean bakedTextureRegistered;

    private static volatile WirelessTerminalSet cachedWirelessSet;

    private GoetyDarGuiCompat() {
    }

    private static ResourceLocation getBakedBgId() {
        ResourceLocation id = bakedBgId;
        if (id == null) {
            id = new ResourceLocation("stannum", "dynamic/goetydargui_dark_altar_bg");
            bakedBgId = id;
        }
        return id;
    }

    public static boolean renderBakedBackground(
            GuiGraphics g, Font font, Component playerInvTitle, int leftPos, int topPos) {
        if (!RenderSystem.isOnRenderThread()) {
            return false;
        }
        if (!ensureBakedTexture()) {
            return false;
        }
        g.m_280163_(getBakedBgId(), leftPos, topPos, 0.0F, 0.0F, SCREEN_W, SCREEN_H, TEX_SIZE, TEX_SIZE);

        String title = Component.m_237115_("gui.goetydargui.dark_altar.title").getString();
        int titleW = font.m_92895_(title);
        g.m_280488_(font, title, leftPos + (SCREEN_W - titleW) / 2, topPos + 5, -3622688);

        String label = playerInvTitle.getString();
        int labelW = font.m_92895_(label);
        g.m_280488_(font, label, leftPos + 6 + (164 - labelW) / 2, topPos + 132, -8750438);
        return true;
    }

    private static boolean ensureBakedTexture() {
        if (bakedTextureRegistered && bakedTexture != null) {
            return true;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc == null || mc.m_91097_() == null) {
            return false;
        }
        try {
            int[] pixels = rasterizeDarkAltarPanel();
            NativeImage image = new NativeImage(NativeImage.Format.RGBA, TEX_SIZE, TEX_SIZE, true);
            for (int y = 0; y < SCREEN_H; y++) {
                int rowOffset = y * SCREEN_W;
                for (int x = 0; x < SCREEN_W; x++) {
                    int argb = pixels[rowOffset + x];
                    int abgr = (argb & 0xFF00FF00)
                            | ((argb & 0x00FF0000) >>> 16)
                            | ((argb & 0x000000FF) << 16);
                    image.m_84988_(x, y, abgr);
                }
            }
            DynamicTexture tex = new DynamicTexture(image);
            mc.m_91097_().m_118495_(getBakedBgId(), tex);
            bakedTexture = tex;
            bakedTextureRegistered = true;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int[] rasterizeDarkAltarPanel() {
        int[] buf = new int[SCREEN_W * SCREEN_H];

        // 1. drawOuterFrame
        fillRect(buf, 0, 0, SCREEN_W, SCREEN_H, -15921894);
        fillRect(buf, 2, 2, SCREEN_W - 2, SCREEN_H - 2, -15395542);
        drawRectBorder(buf, 2, 2, SCREEN_W - 4, SCREEN_H - 4, -11908502, -16119275);

        // 2. drawPedestalArea
        fillRect(buf, 6, 16, 6 + 164, 16 + 108, -15066571);
        drawRectBorder(buf, 6, 16, 164, 108, -11908502, -16119275);

        // 3. drawRitualCircle
        for (int r = 30; r <= 44; r += 4) {
            double alpha = (double) (r - 30) / 14.0 * 0.15;
            int a = (int) (alpha * 255.0);
            int color = (a << 24) | 0x553388;
            drawCircleOutline(buf, 88, 68, r, color);
        }

        // 4. drawCraftingArrows
        int cx = 88;
        int cy = 68;
        int[][] positions = DarkAltarMenu.PEDESTAL_SLOT_POSITIONS;
        for (int i = 0; i < 12 && i < positions.length; i++) {
            int[] pos = positions[i];
            int px = pos[0] + 9;
            double dx = cx - px;
            int py = pos[1] + 9;
            double dy = cy - py;
            double dist = Math.sqrt(dx * dx + dy * dy);
            if (dist <= 0.0) {
                continue;
            }
            dx /= dist;
            dy /= dist;
            int startX = (int) ((double) px + dx * 10.0);
            int startY = (int) ((double) py + dy * 10.0);
            int endX = (int) ((double) cx - dx * 14.0);
            int endY = (int) ((double) cy - dy * 14.0);
            drawLine(buf, startX, startY, endX, endY, -12961184);
            int tipLen = 4;
            int tx1 = (int) ((double) endX - dx * (double) tipLen + dy * (double) tipLen);
            int ty1 = (int) ((double) endY - dy * (double) tipLen - dx * (double) tipLen);
            int tx2 = (int) ((double) endX - dx * (double) tipLen - dy * (double) tipLen);
            int ty2 = (int) ((double) endY - dy * (double) tipLen + dx * (double) tipLen);
            drawLine(buf, endX, endY, tx1, ty1, -10465152);
            drawLine(buf, endX, endY, tx2, ty2, -10465152);
        }

        // 5. drawPlayerInventoryPanel
        int invPx = 6;
        int invPy = 128;
        int invPw = SCREEN_W - 12;
        int invPh = SCREEN_H - 128 - 6;
        fillRect(buf, invPx, invPy, invPx + invPw, invPy + invPh, -15592918);
        drawRectBorder(buf, invPx, invPy, invPw, invPh, -11908502, -16119275);
        fillRect(buf, 2, invPy - 2, SCREEN_W - 2, invPy, -12961195);

        // 6. drawAllSlotBackgrounds
        for (int i = 0; i < positions.length; i++) {
            int[] pos = positions[i];
            drawSlot(buf, pos[0], pos[1], -14671816, -11184784, -15724512);
        }
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 9; j++) {
                drawSlot(buf, 8 + j * 18, 132 + i * 18, -14934990, -11908512, -15856100);
            }
        }
        for (int j = 0; j < 9; j++) {
            drawSlot(buf, 8 + j * 18, 190, -14934990, -11908512, -15856100);
        }

        // 7. drawAltarSlot
        int ax = 88 - 11;
        int ay = 68 - 11;
        for (int r = 2; r <= 4; r++) {
            int alpha = 40 - r * 10;
            int glowColor = (alpha << 24) | 0x8866AA;
            fillRect(buf, ax - r, ay - r, ax + 22 + r, ay + 22 + r, glowColor);
        }
        fillRect(buf, ax, ay, ax + 22, ay + 22, -11193464);
        drawRectBorder(buf, ax, ay, 22, 22, -8956502, -16119275);
        fillRect(buf, ax + 2, ay + 2, ax + 20, ay + 20, -14017990);
        drawRectBorder(buf, ax + 2, ay + 2, 18, 18, -16119275, -10074966);

        return buf;
    }

    private static void drawSlot(int[] buf, int sx, int sy, int bg, int top, int bottom) {
        fillRect(buf, sx, sy, sx + 18, sy + 18, bg);
        fillRect(buf, sx, sy, sx + 18, sy + 1, top);
        fillRect(buf, sx, sy, sx + 1, sy + 18, top);
        fillRect(buf, sx + 17, sy, sx + 18, sy + 18, bottom);
        fillRect(buf, sx, sy + 17, sx + 18, sy + 18, bottom);
    }

    private static void drawRectBorder(int[] buf, int bx, int by, int bw, int bh, int light, int dark) {
        fillRect(buf, bx, by, bx + bw, by + 1, light);
        fillRect(buf, bx, by, bx + 1, by + bh, light);
        fillRect(buf, bx + bw - 1, by, bx + bw, by + bh, dark);
        fillRect(buf, bx, by + bh - 1, bx + bw, by + bh, dark);
    }

    private static void drawCircleOutline(int[] buf, int cx, int cy, int r, int color) {
        int d = 3 - 2 * r;
        int py = r;
        for (int px = 0; px <= py; px++) {
            plotPixel(buf, cx + px, cy + py, color);
            plotPixel(buf, cx - px, cy + py, color);
            plotPixel(buf, cx + px, cy - py, color);
            plotPixel(buf, cx - px, cy - py, color);
            plotPixel(buf, cx + py, cy + px, color);
            plotPixel(buf, cx - py, cy + px, color);
            plotPixel(buf, cx + py, cy - px, color);
            plotPixel(buf, cx - py, cy - px, color);
            if (d < 0) {
                d += 4 * px + 6;
            } else {
                d += 4 * (px - py) + 10;
                py--;
            }
        }
    }

    private static void drawLine(int[] buf, int x1, int y1, int x2, int y2, int color) {
        int dx = Math.abs(x2 - x1);
        int dy = Math.abs(y2 - y1);
        int sx = x1 < x2 ? 1 : -1;
        int sy = y1 < y2 ? 1 : -1;
        int err = dx - dy;
        int x = x1;
        int y = y1;
        while (true) {
            plotPixel(buf, x, y, color);
            if (x == x2 && y == y2) {
                break;
            }
            int e2 = 2 * err;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
        }
    }

    private static void plotPixel(int[] buf, int x, int y, int argb) {
        if (x >= 0 && x < SCREEN_W && y >= 0 && y < SCREEN_H) {
            blendInto(buf, y * SCREEN_W + x, argb);
        }
    }

    private static void fillRect(int[] buf, int x1, int y1, int x2, int y2, int argb) {
        if (x1 > x2) {
            int t = x1;
            x1 = x2;
            x2 = t;
        }
        if (y1 > y2) {
            int t = y1;
            y1 = y2;
            y2 = t;
        }
        int sa = (argb >>> 24) & 0xFF;
        if (sa == 0) {
            return;
        }
        int startX = Math.max(0, x1);
        int endX = Math.min(SCREEN_W, x2);
        int startY = Math.max(0, y1);
        int endY = Math.min(SCREEN_H, y2);
        if (startX >= endX || startY >= endY) {
            return;
        }
        if (sa == 255) {
            int opaque = 0xFF000000 | (argb & 0x00FFFFFF);
            for (int y = startY; y < endY; y++) {
                int row = y * SCREEN_W;
                for (int x = startX; x < endX; x++) {
                    buf[row + x] = opaque;
                }
            }
        } else {
            for (int y = startY; y < endY; y++) {
                int row = y * SCREEN_W;
                for (int x = startX; x < endX; x++) {
                    blendInto(buf, row + x, argb);
                }
            }
        }
    }

    private static void blendInto(int[] buf, int idx, int srcArgb) {
        int sa = (srcArgb >>> 24) & 0xFF;
        if (sa == 0) {
            return;
        }
        if (sa == 255) {
            buf[idx] = 0xFF000000 | (srcArgb & 0x00FFFFFF);
            return;
        }
        int dst = buf[idx];
        int invA = 255 - sa;
        int sr = (srcArgb >>> 16) & 0xFF;
        int sg = (srcArgb >>> 8) & 0xFF;
        int sb = srcArgb & 0xFF;
        int dr = (dst >>> 16) & 0xFF;
        int dg = (dst >>> 8) & 0xFF;
        int db = dst & 0xFF;
        int or = (sr * sa + dr * invA + 127) / 255;
        int og = (sg * sa + dg * invA + 127) / 255;
        int ob = (sb * sa + db * invA + 127) / 255;
        buf[idx] = 0xFF000000 | (or << 16) | (og << 8) | ob;
    }

    /**
     * Scans loaded chunks intersecting {@code [center - range, center + range]} and sorts matching
     * pedestals by {@code atan2(dz, dx)} with exact {@code (dx, dy, dz)} tie-breaking matching the
     * upstream nested {@code x -> y -> z} loop + stable TimSort.
     */
    public static List<PedestalBlockEntity> findNearbyPedestalsFast(Level level, BlockPos center) {
        ArrayList<PedestalBlockEntity> result = new ArrayList<>();
        if (level == null || center == null) {
            return result;
        }
        int range = Ritual.PEDESTAL_RANGE;
        int cx0 = center.m_123341_();
        int cy0 = center.m_123342_();
        int cz0 = center.m_123343_();
        int minX = cx0 - range;
        int maxX = cx0 + range;
        int minY = cy0 - range;
        int maxY = cy0 + range;
        int minZ = cz0 - range;
        int maxZ = cz0 + range;

        int minChunkX = minX >> 4;
        int maxChunkX = maxX >> 4;
        int minChunkZ = minZ >> 4;
        int maxChunkZ = maxZ >> 4;

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!level.m_7232_(chunkX, chunkZ)) {
                    continue;
                }
                LevelChunk chunk = level.m_6325_(chunkX, chunkZ);
                Map<BlockPos, BlockEntity> blockEntities = chunk.m_62954_();
                if (blockEntities.isEmpty()) {
                    continue;
                }
                for (BlockEntity be : blockEntities.values()) {
                    if (be == null || be.m_58901_()
                            || !(be instanceof PedestalBlockEntity pedestal)
                            || be instanceof DarkAltarBlockEntity) {
                        continue;
                    }
                    BlockPos pos = be.m_58899_();
                    int px = pos.m_123341_();
                    int py = pos.m_123342_();
                    int pz = pos.m_123343_();
                    if (px >= minX && px <= maxX && py >= minY && py <= maxY && pz >= minZ && pz <= maxZ) {
                        result.add(pedestal);
                    }
                }
            }
        }

        if (result.size() > 1) {
            result.sort((a, b) -> {
                BlockPos pa = a.m_58899_();
                BlockPos pb = b.m_58899_();
                int dxa = pa.m_123341_() - cx0;
                int dza = pa.m_123343_() - cz0;
                int dxb = pb.m_123341_() - cx0;
                int dzb = pb.m_123343_() - cz0;
                int cmp = Double.compare(Math.atan2(dza, dxa), Math.atan2(dzb, dxb));
                if (cmp != 0) {
                    return cmp;
                }
                if (dxa != dxb) {
                    return Integer.compare(dxa, dxb);
                }
                int dya = pa.m_123342_() - cy0;
                int dyb = pb.m_123342_() - cy0;
                if (dya != dyb) {
                    return Integer.compare(dya, dyb);
                }
                return Integer.compare(dza, dzb);
            });
        }
        return result;
    }

    /**
     * Resolves the 7 wireless RS terminal items once per registry state, then checks player
     * inventory and Curios in a single pass while preserving upstream priority order.
     */
    public static ItemStack findWirelessGridFast(Player player) {
        if (player == null) {
            return ItemStack.f_41583_;
        }
        WirelessTerminalSet terminals = getWirelessTerminals();
        if (terminals.orderedItems.length == 0) {
            return ItemStack.f_41583_;
        }

        Inventory inv = player.m_150109_();
        int invSize = inv.m_6643_();
        ItemStack bestInvMatch = ItemStack.f_41583_;
        int bestPriority = Integer.MAX_VALUE;
        for (int i = 0; i < invSize; i++) {
            ItemStack stack = inv.m_8020_(i);
            if (stack.m_41619_()) {
                continue;
            }
            Integer prio = terminals.priorityByItem.get(stack.m_41720_());
            if (prio != null && prio < bestPriority) {
                bestPriority = prio;
                bestInvMatch = stack;
                if (prio == 0) {
                    return bestInvMatch;
                }
            }
        }
        if (!bestInvMatch.m_41619_()) {
            return bestInvMatch;
        }

        return findInCuriosSinglePass(player, terminals);
    }

    private static ItemStack findInCuriosSinglePass(Player player, WirelessTerminalSet terminals) {
        try {
            Optional<ICuriosItemHandler> opt = CuriosApi.getCuriosInventory(player).resolve();
            if (opt.isPresent()) {
                ItemStack found = scanCuriosHandler(opt.get(), terminals);
                if (!found.m_41619_()) {
                    return found;
                }
            }
        } catch (Exception ignored) {
        }
        try {
            Optional<ICuriosItemHandler> opt = player.getCapability(CuriosCapability.INVENTORY).resolve();
            if (opt.isPresent()) {
                ItemStack found = scanCuriosHandler(opt.get(), terminals);
                if (!found.m_41619_()) {
                    return found;
                }
            }
        } catch (Exception ignored) {
        }
        return ItemStack.f_41583_;
    }

    private static ItemStack scanCuriosHandler(ICuriosItemHandler handler, WirelessTerminalSet terminals) {
        Optional<SlotResult> anyHit = handler.findFirstCurio(
                s -> !s.m_41619_() && terminals.priorityByItem.containsKey(s.m_41720_()));
        if (anyHit.isEmpty()) {
            boolean anyInMap = false;
            for (ICurioStacksHandler stacksHandler : handler.getCurios().values()) {
                int slots = stacksHandler.getSlots();
                for (int i = 0; i < slots; i++) {
                    ItemStack stack = stacksHandler.getStacks().getStackInSlot(i);
                    if (!stack.m_41619_() && terminals.priorityByItem.containsKey(stack.m_41720_())) {
                        anyInMap = true;
                        break;
                    }
                }
                if (anyInMap) {
                    break;
                }
            }
            if (!anyInMap) {
                return ItemStack.f_41583_;
            }
        }
        // Only when the player actually carries a wireless terminal in Curios, preserve exact terminal ID priority
        for (Item item : terminals.orderedItems) {
            Optional<SlotResult> res = handler.findFirstCurio(s -> s.m_41720_() == item);
            if (res.isPresent()) {
                return res.get().stack();
            }
            for (ICurioStacksHandler stacksHandler : handler.getCurios().values()) {
                int slots = stacksHandler.getSlots();
                for (int i = 0; i < slots; i++) {
                    ItemStack stack = stacksHandler.getStacks().getStackInSlot(i);
                    if (!stack.m_41619_() && stack.m_41720_() == item) {
                        return stack;
                    }
                }
            }
        }
        return ItemStack.f_41583_;
    }

    private static WirelessTerminalSet getWirelessTerminals() {
        int registrySize = ForgeRegistries.ITEMS.getKeys().size();
        WirelessTerminalSet current = cachedWirelessSet;
        if (current != null && current.registrySize == registrySize) {
            return current;
        }
        IdentityHashMap<Item, Integer> map = new IdentityHashMap<>(8);
        ArrayList<Item> ordered = new ArrayList<>(WIRELESS_TERMINAL_IDS.length);
        for (String id : WIRELESS_TERMINAL_IDS) {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
            if (item != null && item != Items.f_41852_ && !map.containsKey(item)) {
                map.put(item, ordered.size());
                ordered.add(item);
            }
        }
        WirelessTerminalSet built = new WirelessTerminalSet(
                registrySize,
                ordered.toArray(new Item[0]),
                map.isEmpty() ? Collections.emptyMap() : map);
        cachedWirelessSet = built;
        return built;
    }

    public static void clearRenderCaches() {
        if (RenderSystem.isOnRenderThread()) {
            releaseBakedTexture();
        } else {
            RenderSystem.recordRenderCall(GoetyDarGuiCompat::releaseBakedTexture);
        }
    }

    private static void releaseBakedTexture() {
        bakedTextureRegistered = false;
        DynamicTexture old = bakedTexture;
        bakedTexture = null;
        if (old != null) {
            try {
                Minecraft mc = Minecraft.m_91087_();
                if (mc != null && mc.m_91097_() != null && bakedBgId != null) {
                    mc.m_91097_().m_118513_(bakedBgId);
                } else {
                    old.close();
                }
            } catch (Throwable ignored) {
                try {
                    old.close();
                } catch (Throwable ignored2) {
                }
            }
        }
    }

    private record WirelessTerminalSet(int registrySize, Item[] orderedItems, Map<Item, Integer> priorityByItem) {
        Set<Item> items() {
            return priorityByItem.keySet();
        }
    }
}
