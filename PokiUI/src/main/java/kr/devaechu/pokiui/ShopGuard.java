package kr.devaechu.pokiui;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * SimpleShopJS 상점 클릭 손보기 (SimpleShopJS 는 안 고치고 리플렉션으로).
 *
 * 1) 마우스휠 구매 막기 — Mouse Tweaks 휠은 "상점 칸 클릭 + 내 인벤 칸 클릭"을 한 번에 보낸다.
 *    상점 칸 클릭을 2틱 미뤄 두고, 그 사이(또는 바로 전)에 다른 칸 클릭이 같이 오면 버림.
 *    혼자 온 클릭만 SimpleShopJS 에 다시 넘김 (사람이 누른 클릭은 0.1초 늦게 처리될 뿐 그대로).
 * 2) 시프트+우클릭 판매 — 원래는 64개 있어야만 팔림. 64개보다 적게 있으면 가진 만큼 팔기
 *    (SimpleShopJS 의 Ctrl+Q '전부 팔기'와 같은 처리를 부름).
 *
 * 막는 방법: SimpleShopJS 는 취소된 클릭도 처리해서, 상점을 막 열었을 때 쓰는 '잠깐 클릭 막기' 기록
 * (GuiSessionManager.openBlockUntil)을 아주 짧게 걸어 그 클릭만 무시하게 함.
 */
final class ShopGuard implements Listener {

    /** 미루는 틱 */
    private static final int DELAY_TICKS = 2;
    /** 상점 칸 클릭 바로 전에 다른 칸 클릭이 있었으면 휠로 봄 (ms) */
    private static final long PAIR_MS = 100;
    /** SimpleShopJS 가 이 클릭만 무시하게 거는 시간 (ms) */
    private static final long BLOCK_MS = 20;
    private static final int BULK = 64;

    private final PokiUI plugin;
    boolean blockWheel = true;
    boolean sellPartial = true;

    // SimpleShopJS 리플렉션
    private Object sessions;          // GuiSessionManager
    private Object shops;             // ShopManager
    private Method mGetSession, mSessionType, mSessionShop, mGetShop, mContents, mSellPrice;
    private Map<UUID, Long> openBlockUntil;
    private Object shopListener;
    private Method mOnClick, mSellAll, mCount;
    private boolean ready;

    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Long> lastOther = new HashMap<>();
    private boolean replaying;

    private static final class Pending {
        final Inventory top;
        final int raw;
        final ClickType click;
        final InventoryAction action;
        boolean dropped;

        Pending(Inventory top, int raw, ClickType click, InventoryAction action) {
            this.top = top;
            this.raw = raw;
            this.click = click;
            this.action = action;
        }
    }

    ShopGuard(PokiUI plugin) {
        this.plugin = plugin;
    }

    /** SimpleShopJS 가 켜진 뒤에 부름. 실패하면 false (그럼 아무것도 안 함) */
    @SuppressWarnings("unchecked")
    boolean hook() {
        ready = false;
        Plugin ssj = Bukkit.getPluginManager().getPlugin("SimpleShopJS");
        if (ssj == null || !ssj.isEnabled()) return false;
        try {
            ClassLoader cl = ssj.getClass().getClassLoader();
            sessions = ssj.getClass().getMethod("getGuiSessionManager").invoke(ssj);
            shops = ssj.getClass().getMethod("getShopManager").invoke(ssj);
            mGetSession = sessions.getClass().getMethod("get", Player.class);
            Field f = sessions.getClass().getDeclaredField("openBlockUntil");
            f.setAccessible(true);
            openBlockUntil = (Map<UUID, Long>) f.get(sessions);

            Class<?> cSession = Class.forName("simpleshopjs.simpleshopjs.gui.GuiSession", false, cl);
            mSessionType = cSession.getMethod("getType");
            mSessionShop = cSession.getMethod("getShopName");
            mGetShop = shops.getClass().getMethod("getShop", String.class);
            Class<?> cShop = Class.forName("simpleshopjs.simpleshopjs.model.Shop", false, cl);
            mContents = cShop.getMethod("getContents");
            mSellPrice = cShop.getMethod("getSellPrice", int.class);

            for (RegisteredListener rl : HandlerList.getRegisteredListeners(ssj)) {
                if (rl.getListener().getClass().getName().endsWith(".ShopListener")) {
                    shopListener = rl.getListener();
                    break;
                }
            }
            if (shopListener == null) throw new IllegalStateException("ShopListener 없음");
            Class<?> cl2 = shopListener.getClass();
            mOnClick = cl2.getMethod("onClick", InventoryClickEvent.class);
            mSellAll = cl2.getDeclaredMethod("handleSellAll", Player.class, cShop, int.class, ItemStack.class);
            mSellAll.setAccessible(true);
            mCount = cl2.getDeclaredMethod("countSimilarItems", PlayerInventory.class, ItemStack.class);
            mCount.setAccessible(true);
            ready = true;
            plugin.getLogger().info("SimpleShopJS 상점 손보기 켜짐 (휠 구매 막기 " + onOff(blockWheel)
                    + ", 시프트+우클릭 남은 만큼 팔기 " + onOff(sellPartial) + ")");
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("SimpleShopJS 상점 손보기를 못 켬 (버전이 바뀌었나?): " + t);
            return false;
        }
    }

    private static String onOff(boolean b) {
        return b ? "켜짐" : "꺼짐";
    }

    private Object shopSession(Player p) throws ReflectiveOperationException {
        Object s = mGetSession.invoke(sessions, p);
        if (s == null) return null;
        Object type = mSessionType.invoke(s);
        return type != null && "SHOP".equals(((Enum<?>) type).name()) ? s : null;
    }

    private boolean justOpened(Player p, long now) {
        Long until = openBlockUntil.get(p.getUniqueId());
        return until != null && now < until;
    }

    private void blockThisClick(Player p, long now) {
        openBlockUntil.merge(p.getUniqueId(), now + BLOCK_MS, Math::max);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!ready || replaying || !(blockWheel || sellPartial)) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        try {
            if (shopSession(p) == null) return;
            long now = System.currentTimeMillis();
            UUID id = p.getUniqueId();
            Inventory top = e.getView().getTopInventory();
            int raw = e.getRawSlot();
            Pending pd = pending.get(id);

            if (raw < 0 || raw >= top.getSize()) {
                // 내 인벤 칸 (SimpleShopJS 는 취소만 하고 무시)
                lastOther.put(id, now);
                if (pd != null) pd.dropped = true; // 휠: 상점 칸 클릭 다음에 바로 내 칸 클릭
                return;
            }

            if (justOpened(p, now)) { // 막 열었거나 방금 막은 클릭 바로 뒤 — SimpleShopJS 가 알아서 막음
                if (pd != null) pd.dropped = true;
                return;
            }

            ClickType c = e.getClick();
            if (c != ClickType.LEFT && c != ClickType.RIGHT && c != ClickType.SHIFT_LEFT && c != ClickType.SHIFT_RIGHT) return;
            ItemStack shown = top.getItem(raw);
            if (shown == null || shown.getType().isAir()) return;

            boolean wantPartial = sellPartial && c == ClickType.SHIFT_RIGHT;
            if (!blockWheel && !wantPartial) return;

            // 이 클릭은 SimpleShopJS 가 지금 처리하지 않게 → 아래에서 다시 넘김
            e.setCancelled(true);
            blockThisClick(p, now);

            if (blockWheel) {
                if (pd != null) { // 한 틱 안에 상점 칸 클릭이 또 → 휠
                    pd.dropped = true;
                    return;
                }
                Long lo = lastOther.get(id);
                if (lo != null && now - lo < PAIR_MS) return; // 휠: 내 칸 클릭 다음에 바로 상점 칸 클릭
            }

            Pending np = new Pending(top, raw, c, e.getAction());
            pending.put(id, np);
            Bukkit.getScheduler().runTaskLater(plugin, () -> resolve(p, np), blockWheel ? DELAY_TICKS : 1);
        } catch (Throwable t) {
            plugin.getLogger().warning("상점 클릭 처리 오류: " + t);
        }
    }

    private void resolve(Player p, Pending pd) {
        UUID id = p.getUniqueId();
        if (pending.get(id) == pd) pending.remove(id);
        if (!p.isOnline()) return;
        if (pd.dropped) {
            p.updateInventory();
            return;
        }
        try {
            if (p.getOpenInventory().getTopInventory() != pd.top) return; // 그 사이 창을 닫음
            Object session = shopSession(p);
            if (session == null) return;
            Object shop = mGetShop.invoke(shops, (String) mSessionShop.invoke(session));
            if (shop == null) return;

            if (sellPartial && pd.click == ClickType.SHIFT_RIGHT) {
                ItemStack[] contents = (ItemStack[]) mContents.invoke(shop);
                ItemStack item = pd.raw < contents.length ? contents[pd.raw] : null;
                double price = (double) mSellPrice.invoke(shop, pd.raw);
                if (item != null && !item.getType().isAir() && price > 0) {
                    int have = (int) mCount.invoke(shopListener, p.getInventory(), item);
                    if (have > 0 && have < BULK) {
                        mSellAll.invoke(shopListener, p, shop, pd.raw, item);
                        p.updateInventory();
                        return;
                    }
                }
            }

            InventoryClickEvent ev = new InventoryClickEvent(p.getOpenInventory(), InventoryType.SlotType.CONTAINER,
                    pd.raw, pd.click, pd.action);
            replaying = true;
            try {
                mOnClick.invoke(shopListener, ev);
            } finally {
                replaying = false;
            }
            p.updateInventory();
        } catch (Throwable t) {
            plugin.getLogger().warning("상점 클릭 다시 넘기기 오류: " + t);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
        lastOther.remove(e.getPlayer().getUniqueId());
    }
}
