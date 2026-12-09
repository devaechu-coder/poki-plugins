package kr.devaechu.pokiname;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scheduler.BukkitTask;
import java.util.HashMap;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 포키 서버 이름표 플러그인.
 * 패킷을 건드리지 않고 Bukkit 기본 API(스코어보드 팀, 플레이어 목록 이름, 탭 머리말)만 쓴다.
 * 아크라이트 같은 하이브리드 서버에서 모드 차원 이동을 방해하지 않게 하려는 목적.
 */
public final class PokiName extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    private static final String TEAM_PREFIX = "pn_";
    private static final Pattern HEX = Pattern.compile("&#([0-9a-fA-F]{6})");

    /** uuid -> [마크 닉, 한글닉] */
    private final Map<UUID, String[]> nicks = new LinkedHashMap<>();
    /** 채팅용 한글닉 (채팅 이벤트는 비동기라 따로, 메인 스레드에서만 씀) */
    private final Map<UUID, String> chatNick = new java.util.concurrent.ConcurrentHashMap<>();
    private File dataFile;
    private static final String TAG = "pokiname_tag";
    /** 플레이어 머리 위 한글닉 글씨 */
    private final Map<UUID, TextDisplay> tags = new HashMap<>();
    private final Map<UUID, String> tagText = new HashMap<>();
    private BukkitTask tagTask;
    /** 플레이어가 지금 월드에 머문 틱 수 (접속·차원 이동 직후엔 이름표를 잠깐 안 띄움) */
    private final Map<UUID, String> lastWorld = new HashMap<>();
    private final Map<UUID, Integer> stableTicks = new HashMap<>();
    private int tickCount = 0;
    /** 소지금 순위 (Vault) */
    private MoneyRank moneyRank;
    /** 코블달러 순위 (CobbleDollars 모드) */
    private CobbleRank cobbleRank;
    /** 바이옴 표시 이름 */
    private BiomeName biomeName;
    /** 칭호 */
    private Titles titles;
    /** 머리 위 마을 표시 (PokiTown) */
    private TownLink town;
    /** 이름표 안에 글씨 칭호 줄이 있는 사람 (배지를 한 줄 더 올림) */
    private final java.util.Set<UUID> textLine = new java.util.HashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        warnConfigError(null);
        upgradeConfig();
        dataFile = new File(getDataFolder(), "nicknames.yml");
        loadNicks();
        if (!getConfig().getBoolean("import.nickname-plugin-done", false)) {
            int n = importNickNamePlugin(false);
            if (n >= 0) {
                getConfig().set("import.nickname-plugin-done", true);
                saveConfig();
            }
        }
        titles = new Titles(this);
        titles.load();
        town = new TownLink(this);
        if (town.connect()) getLogger().info("PokiTown 연결: 머리 위 마을 표시 " + (townEnabled() ? "켜짐" : "꺼짐 (config title.town.enabled)"));
        else getLogger().info("PokiTown 없음 → 머리 위 마을 표시 꺼짐 (한글닉·칭호는 그대로)");

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(new NickArgs(this), this);
        PluginCommand cmd = getCommand("pnick");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        PluginCommand tcmd = getCommand("ptitle");
        if (tcmd != null) {
            tcmd.setExecutor(titles);
            tcmd.setTabCompleter(titles);
        }
        cleanupStrayTags();
        for (Player p : Bukkit.getOnlinePlayers()) apply(p);
        refreshHeaders();
        tagTask = Bukkit.getScheduler().runTaskTimer(this, this::tickTags, 1L, 1L);

        moneyRank = new MoneyRank(this);
        moneyRank.start();
        cobbleRank = new CobbleRank(this);
        cobbleRank.start();
        biomeName = new BiomeName(this);
        biomeName.start();
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new PokiExpansion(this).register();
            getLogger().info("PlaceholderAPI 연결: %pokiname_nick%, %pokiname_money_1% 등 사용 가능");
            // 예전 NickName 플러그인을 뺐을 때 %nickname_name% 를 쓰던 스코어보드·Skript 가 안 깨지게 (서버 다 켜진 뒤 확인)
            Bukkit.getScheduler().runTask(this, () -> {
                Plugin old = Bukkit.getPluginManager().getPlugin("NickName");
                if (old != null && old.isEnabled()) {
                    getLogger().warning("NickName 플러그인이 아직 켜져 있어요 — 머리 위 이름표가 겹칠 수 있으니 빼 주세요 (한글닉은 이미 가져옴)");
                } else if (new PokiExpansion(this, "nickname").register()) {
                    getLogger().info("PlaceholderAPI: %nickname_name% 도 한글닉으로 대답 (예전 NickName 호환)");
                }
            });
        }
        getLogger().info("한글닉 " + nicks.size() + "개 불러옴");
    }

    @Override
    public void onDisable() {
        if (tagTask != null) tagTask.cancel();
        if (moneyRank != null) moneyRank.stop();
        if (cobbleRank != null) cobbleRank.stop();
        if (biomeName != null) biomeName.stop();
        for (UUID id : new ArrayList<>(tags.keySet())) removeTag(id);
        if (titles != null) { titles.removeAll(); titles.close(); }
    }

    // ---------- 이벤트 ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String[] v = nicks.get(p.getUniqueId());
        if (v != null && !v[0].equals(p.getName())) { // 마크 닉이 바뀌었으면 갱신
            v[0] = p.getName();
            saveNicks();
        }
        titles.onJoin(p);
        apply(p);
        refreshHeaders();
    }

    /** 채팅: "한글닉: 메시지" (NickName 플러그인이 하던 것). 한글닉 없는 사람은 안 건드림 */
    @EventHandler(priority = org.bukkit.event.EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(org.bukkit.event.player.AsyncPlayerChatEvent e) {
        FileConfiguration c = getConfig();
        if (!c.getBoolean("chat.enabled", true)) return;
        String nick = chatNick.get(e.getPlayer().getUniqueId());
        if (nick == null || nick.isBlank()) return;
        String fmt = color(c.getString("chat.format", "{nick}&f: {message}")
                .replace("{nick}", nick).replace("{name}", e.getPlayer().getName()));
        // String.format 형식이라 % 는 %% 로, 메시지 자리는 %2$s
        fmt = fmt.replace("%", "%%").replace("{message}", "%2$s");
        try { e.setFormat(fmt); } catch (RuntimeException ignored) { }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        chatNick.remove(e.getPlayer().getUniqueId());
        UUID qid = e.getPlayer().getUniqueId();
        removeTag(qid);
        titles.remove(qid);
        textLine.remove(qid);
        tagText.remove(qid);
        lastWorld.remove(qid);
        stableTicks.remove(qid);
        // 나간 직후엔 아직 접속자로 잡혀서 1틱 뒤에 갱신
        Bukkit.getScheduler().runTaskLater(this, this::refreshHeaders, 1L);
    }

    // ---------- 적용 ----------

    private void apply(Player p) {
        FileConfiguration c = getConfig();
        String[] v = nicks.get(p.getUniqueId());
        if (v != null) chatNick.put(p.getUniqueId(), v[1]); else chatNick.remove(p.getUniqueId());
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        String teamName = teamName(p.getUniqueId());
        Team team = sb.getTeam(teamName);

        String title = titles.chatPrefix(p.getUniqueId());
        // 머리 위: [글씨 칭호] 줄 + [마을] 한글닉 (display 모드만, 같은 엔티티 안에)
        String textTitle = displayMode() ? titles.overheadTextLine(p.getUniqueId()) : "";
        String townTag = townTag(p.getUniqueId());
        if (textTitle.isEmpty()) textLine.remove(p.getUniqueId()); else textLine.add(p.getUniqueId());

        if (v == null && displayMode() && (!textTitle.isEmpty() || !townTag.isEmpty())) {
            // 한글닉은 없지만 머리 위에 붙일 게 있음 → 마크닉으로 한글닉 이름표와 같은 규칙
            v = new String[]{p.getName(), p.getName()};
        }

        if (v == null) {
            textLine.remove(p.getUniqueId());
            removeTag(p.getUniqueId());
            tagText.remove(p.getUniqueId());
            if (team != null) team.unregister();
            if (title.isEmpty()) {
                p.setPlayerListName(null);
                p.setDisplayName(null);
            } else {
                // 한글닉은 없지만 칭호는 있음 → 마크닉 앞에 칭호
                p.setPlayerListName(color(c.getString("tab-name", "{title}&f{nick}").replace("{title}", title).replace("{nick}", p.getName()).replace("{name}", p.getName())));
                p.setDisplayName(color(c.getString("display-name", "{title}{nick}").replace("{title}", title).replace("{nick}", p.getName()).replace("{name}", p.getName())));
            }
            return;
        }
        String nick = v[1];

        boolean hiddenWorld = hiddenWorld(p);
        if (team == null) team = sb.registerNewTeam(teamName);
        Team old = sb.getEntryTeam(p.getName());
        // 이름표 숨김 월드(데바데 등)에서는 미니게임이 넣은 팀을 건드리지 않음
        if (!hiddenWorld && old != null && !old.getName().equals(teamName)) old.removeEntry(p.getName());
        if (displayMode()) {
            // 원래 이름표는 숨기고, 한글닉 글씨를 따로 띄운다 (tickTags)
            team.setPrefix("");
            team.setSuffix("");
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
            String line = color(townTag) + color(c.getString("nametag.display-text", "&f{nick}").replace("{nick}", nick).replace("{name}", p.getName()));
            String full = textTitle.isEmpty() ? line : textTitle + "\n" + line;
            String before = tagText.put(p.getUniqueId(), full);
            TextDisplay d = tags.get(p.getUniqueId());
            // 글씨가 같으면 안 건드림
            if (d != null && d.isValid() && !full.equals(before)) d.setText(full);
        } else {
            // 팀 접두사 + 원래 이름
            removeTag(p.getUniqueId());
            tagText.remove(p.getUniqueId());
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.ALWAYS);
            team.setPrefix(color(townTag) + color(c.getString("nametag.prefix", "&f{nick} &7").replace("{nick}", nick)));
            team.setSuffix(color(c.getString("nametag.suffix", "").replace("{nick}", nick)));
            try {
                team.setColor(ChatColor.valueOf(c.getString("nametag.name-color", "GRAY").toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                team.setColor(ChatColor.GRAY);
            }
        }
        if (!hiddenWorld) team.addEntry(p.getName());

        // Tab 목록 이름 / 채팅 이름
        p.setPlayerListName(color(c.getString("tab-name", "{title}&f{nick}").replace("{title}", title).replace("{nick}", nick).replace("{name}", p.getName())));
        p.setDisplayName(color(c.getString("display-name", "{title}{nick}").replace("{title}", title).replace("{nick}", nick).replace("{name}", p.getName())));
    }

    /** 칭호·마을이 바뀌었을 때 등 — 이름표·Tab·채팅 이름 다시 적용 */
    void refresh(Player p) {
        apply(p);
    }

    boolean townEnabled() {
        return getConfig().getBoolean("title.town.enabled", false);
    }

    /** 이름 앞에 붙일 마을 표시 (색 코드 그대로, 없으면 ""). 알바는 안 붙음 (주민만) */
    String townTag(UUID id) {
        if (!townEnabled() || town == null || !town.connected()) return "";
        Map<String, String> t = town.townOf(id);
        if (t == null) return "";
        return getConfig().getString("title.town.format", "{color}[{town}]&r ")
                .replace("{color}", t.getOrDefault("color", "&f"))
                .replace("{town}", townName(t));
    }

    /** %pokiname_town% — 마을 이름(색 포함), 없으면 "" */
    String townPlain(UUID id) {
        if (town == null || !town.connected()) return "";
        Map<String, String> t = town.townOf(id);
        return t == null ? "" : t.getOrDefault("color", "") + townName(t);
    }

    /** 운영진이 정한 이름은 그대로, Towny 이름은 최대 글자 수 넘으면 … */
    private String townName(Map<String, String> t) {
        String n = t.getOrDefault("display", "");
        if ("1".equals(t.get("custom"))) return n;
        int max = getConfig().getInt("title.town.max-length", 8);
        String plain = stripColor(n);
        if (max > 0 && plain.codePointCount(0, plain.length()) > max)
            return plain.substring(0, plain.offsetByCodePoints(0, max)) + "…";
        return n;
    }

    /** 지금 config 형식 버전 — 옛 config 를 고쳐줄 때 올림 */
    private static final int CONFIG_VERSION = 8;
    /** 귓속말 명령어 (마크 기본 + Essentials 별칭) */
    private static final String[] WHISPER = {"msg", "tell", "w", "whisper", "m", "t", "pm"};

    /**
     * 서버에 이미 있던 옛 config.yml 고치기 (플러그인은 있는 config 를 덮어쓰지 않아서).
     * v2: Tab·채팅 이름에 칭호 자리({title}) 넣기, 1등 NPC 이름 바꾸기 명령어 추가, rank-exclude 자리 만들기 — 한 번만 하고, 그 뒤에 지우면 다시 안 넣음.
     */
    /** config.yml 문법 오류 확인. 오류면 그 내용, 괜찮으면 null (오류가 있으면 마크가 config 를 통째로 무시하고 기본값을 씀) */
    String configError() {
        File f = new File(getDataFolder(), "config.yml");
        if (!f.exists()) return null;
        try {
            new YamlConfiguration().load(f);
            return null;
        } catch (Exception ex) {
            return ex.getMessage();
        }
    }

    private void warnConfigError(CommandSender s) {
        String err = configError();
        if (err == null) return;
        getLogger().severe("config.yml 에 문법 오류가 있어서 설정 전체가 무시되고 기본값으로 돌아가는 중! (순위 제외·문구 등 다 안 먹음)");
        getLogger().severe(err);
        if (s != null && !(s instanceof org.bukkit.command.ConsoleCommandSender))
            s.sendMessage(color("&c&lconfig.yml 문법 오류! &c설정이 다 무시되고 있어요. 콘솔에 몇째 줄인지 나와요."));
    }

    private void upgradeConfig() {
        if (configError() != null) {
            // 문법 오류로 비어 있는 설정을 저장하면 파일이 날아가니까 절대 저장 안 함
            getLogger().warning("config.yml 문법 오류 때문에 자동 고치기를 건너뜀 — 오류를 고친 뒤 다시 켜주세요");
            return;
        }
        FileConfiguration c = getConfig();
        int ver = c.contains("config-version", true) ? c.getInt("config-version", 1) : 1;
        if (ver >= CONFIG_VERSION) return;
        for (String key : new String[]{"tab-name", "display-name"}) {
            String v = c.getString(key);
            if (v != null && !v.contains("{title}")) {
                c.set(key, "{title}" + v);
                getLogger().info("config.yml: " + key + " 앞에 칭호 자리({title})를 넣음 → " + c.getString(key));
            }
        }
        // v2: 1등 NPC — 스킨만 바꾸던 기본 명령어에 이름 바꾸기 추가
        List<String> first = c.getStringList("money-rank.on-first-change");
        if (first.size() == 1 && first.get(0).trim().startsWith("npc skin --id ")) {
            String id = first.get(0).trim().substring("npc skin --id ".length()).split(" ")[0];
            List<String> next = new ArrayList<>();
            next.add("npc rename --id " + id + " {nick}");
            next.add(first.get(0));
            c.set("money-rank.on-first-change", next);
            getLogger().info("config.yml: 소지금 1등 NPC 이름도 바꾸게 명령어 추가 → " + next);
        }
        // v3: 소지금 순위가 읽을 돈 플러그인 고르는 자리
        if (c.isConfigurationSection("money-rank") && !c.contains("money-rank.economy", true)) {
            c.set("money-rank.economy", "");
            c.setComments("money-rank.economy", List.of(
                    "어떤 돈 플러그인 잔액으로 순위를 낼지 (Essentials, CMI …). 비우면 Vault 기본",
                    "서버에 돈 플러그인이 여러 개면 유저가 실제로 쓰는 쪽을 적기 — /한글닉 순위확인 으로 지금 읽는 곳 확인"));
            getLogger().info("config.yml: money-rank.economy 자리 추가");
        }
        // v2: 순위 공통 제외 목록 자리 만들기
        if (!c.contains("rank-exclude", true)) {
            c.set("rank-exclude", new ArrayList<String>());
            c.setComments("rank-exclude", List.of(
                    "모든 순위(소지금·코블달러)에서 뺄 사람 — 마크닉 추천(한글닉도 됨). 예: [Dev_Aechu, 서버총괄]",
                    "각 순위의 exclude 와 합쳐짐. 바꾼 뒤 /한글닉 리로드 → 콘솔 \"순위 켜짐 … 제외: [...]\" 로 확인"));
            getLogger().info("config.yml: 순위 공통 제외 목록(rank-exclude) 추가");
        }
        // v4: 명령어에 한글닉 쓰기 (한글닉 → 마크닉으로 바꿔 실행)
        if (!c.contains("nick-commands", true)) {
            c.set("nick-commands-enabled", true);
            c.setComments("nick-commands-enabled", List.of(
                    "명령어에 한글닉을 쓰면 마크닉으로 바꿔서 실행 (예: /tpa 애츄 → /tpa Dev_Aechu). 플레이어가 직접 친 명령어만"));
            Map<String, List<Integer>> def = new LinkedHashMap<>();
            def.put("tp", List.of(1, 2));
            def.put("tpa", List.of(1));
            def.put("마을 초대", List.of(1));
            def.put("마을 강퇴", List.of(1));
            def.put("마을 양도", List.of(1));
            def.put("cobbledollars query", List.of(1));
            for (String w : WHISPER) def.put(w, List.of(1));
            for (var en : def.entrySet()) c.set("nick-commands." + en.getKey(), en.getValue());
            c.setComments("nick-commands", List.of(
                    "\"명령어 낱말\": [바꿀 자리]  — 자리는 명령어 낱말 다음부터 1번. 예: \"마을 초대\": [1] → /마을 초대 <여기>"));
            getLogger().info("config.yml: 명령어 한글닉(nick-commands) 추가");
        }
        // v5: 귓속말 명령어 (/msg 애츄 안녕)
        if (c.isConfigurationSection("nick-commands")) {
            List<String> added = new ArrayList<>();
            for (String w : WHISPER) if (!c.contains("nick-commands." + w, true)) { c.set("nick-commands." + w, List.of(1)); added.add(w); }
            if (!added.isEmpty()) getLogger().info("config.yml: 귓속말 명령어 한글닉 추가 → " + added);
        }
        // v6: 글씨 칭호 · 머리 위 마을 표시
        if (!c.contains("title.text-overhead", true)) {
            c.set("title.text-overhead", true);
            c.setComments("title.text-overhead", List.of("글씨 칭호를 머리 위 한글닉 바로 위 줄에 보일지 (이름표 안에 넣어서 엔티티 안 늘어남)"));
            c.set("title.text-format", "{title}");
            c.setComments("title.text-format", List.of("머리 위 글씨 칭호 형식 ({title} = 색 입힌 [칭호 이름])"));
            c.set("title.text-title-gap", 0.25);
            c.setComments("title.text-title-gap", List.of("글씨 칭호 줄이 있으면 이미지 배지를 이만큼 더 올림 (겹치면 키우기)"));
            getLogger().info("config.yml: 글씨 칭호 설정(title.text-*) 추가");
        }
        if (!c.contains("title.town", true)) {
            c.set("title.town.enabled", false);
            c.setComments("title.town.enabled", List.of("머리 위 한글닉 앞에 마을 이름 (PokiTown 필요). 운영진이 머리 위 확인한 다음 true 로 켜고 /한글닉 리로드"));
            c.set("title.town.format", "{color}[{town}]&r ");
            c.setComments("title.town.format", List.of("{color} 마을 색, {town} 마을 이름"));
            c.set("title.town.max-length", 8);
            c.setComments("title.town.max-length", List.of("Towny 마을 이름이 이보다 길면 … 로 자름 (운영진이 /마을앱 표시 로 정한 이름은 그대로). 0 = 안 자름"));
            getLogger().info("config.yml: 머리 위 마을 표시 설정(title.town) 추가 — 꺼진 상태");
        }
        // v7: 채팅 이름 (NickName 플러그인에서 옮김)
        if (!c.contains("chat", true)) {
            c.set("chat.enabled", true);
            c.setComments("chat", List.of("채팅에 한글닉으로 보이기 (한글닉 없는 사람은 그대로). {nick} 한글닉, {name} 마크닉, {message} 메시지"));
            c.set("chat.format", "{nick}&f: {message}");
            getLogger().info("config.yml: 채팅 한글닉 설정(chat) 추가");
        }
        // v8: 이름표 숨김 월드 (데바데 미니게임)
        if (!c.contains("hide-worlds", true)) {
            c.set("hide-worlds", new ArrayList<>(List.of("deadnight")));
            getLogger().info("config.yml: 이름표 숨김 월드(hide-worlds) 추가");
        }
        c.set("config-version", CONFIG_VERSION);
        saveConfig();
    }

    /** 머리 위 한글닉·칭호를 안 띄우는 월드 (config hide-worlds) */
    private boolean hiddenWorld(Player p) {
        String w = p.getWorld().getName();
        for (String s : getConfig().getStringList("hide-worlds")) if (s != null && s.trim().equalsIgnoreCase(w)) return true;
        return false;
    }

    @EventHandler
    public void onChangedWorld(org.bukkit.event.player.PlayerChangedWorldEvent e) {
        apply(e.getPlayer()); // 숨김 월드에서 나오면 이름표 팀을 다시 맞춤
    }

    private boolean displayMode() {
        return !"prefix".equalsIgnoreCase(getConfig().getString("nametag.mode", "display"));
    }

    /** 매 틱: 한글닉 글씨와 칭호 배지를 플레이어 머리 위로 옮긴다. */
    private void tickTags() {
        tickCount++;
        boolean display = displayMode();
        double offset = 0.6;
        try { offset = Double.parseDouble(getConfig().getString("nametag.height-offset", "0.6")); } catch (NumberFormatException ignored) { }
        double vanillaOffset = getConfig().getDouble("title.vanilla-nametag-offset", 0.6);
        double textGap = getConfig().getDouble("title.text-title-gap", 0.25);
        int waitTicks = 20;
        boolean seeThrough = "true".equalsIgnoreCase(getConfig().getString("nametag.see-through", "false"));
        try { waitTicks = Integer.parseInt(getConfig().getString("nametag.spawn-delay-ticks", "20")); } catch (NumberFormatException ignored) { }

        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            String text = display ? tagText.get(id) : null;

            // 접속·차원 이동 직후: 이름표를 지우고 잠깐 기다렸다가 다시 띄움 (로딩 중 잔상 방지)
            String worldName = p.getWorld().getName();
            if (!worldName.equals(lastWorld.get(id))) {
                lastWorld.put(id, worldName);
                stableTicks.put(id, 0);
                removeTag(id);
                titles.remove(id);
                continue;
            }
            int stable = stableTicks.merge(id, 1, Integer::sum);

            boolean hidden = p.isDead() || p.getGameMode() == GameMode.SPECTATOR || p.isInvisible() || hiddenWorld(p);
            boolean show = !hidden && stable >= waitTicks;

            // 칭호 배지: 한글닉 글씨가 있으면 그 위, 없으면 원래 이름표 위
            Location base = p.getLocation().add(0, p.getHeight() + (text != null ? offset + (textLine.contains(id) ? textGap : 0) : vanillaOffset), 0);
            titles.tick(p, base, show, seeThrough);

            if (text == null) continue;
            if (!show) { removeTag(id); continue; }

            Location at = p.getLocation().add(0, p.getHeight() + offset, 0);
            TextDisplay d = tags.get(id);
            if (d != null && (!d.isValid() || !d.getWorld().getName().equals(worldName)
                    || d.getLocation().distanceSquared(at) > 64)) {
                // 사라졌거나, 다른 월드거나, 멀리 순간이동(8칸 넘게) → 새로 만듦
                removeTag(id);
                d = null;
            }
            if (d == null) {
                d = spawnTag(p, at, text);
                if (d == null) continue;
            } else {
                d.teleport(at);
            }
            d.setSeeThrough(seeThrough && !p.isSneaking());
        }

        // 5초마다 주인 없는 이름표 글씨 정리
        if (tickCount % 100 == 0) cleanupOrphanTags();
    }

    private TextDisplay spawnTag(Player p, Location at, String text) {
        try {
            World w = p.getWorld();
            TextDisplay d = w.spawn(at, TextDisplay.class);
            d.setPersistent(false);
            d.addScoreboardTag(TAG);
            d.setBillboard(Display.Billboard.CENTER);
            d.setTeleportDuration(1);
            d.setViewRange(0.5f);
            d.setShadowed(false);
            d.setText(text);
            p.hideEntity(this, d); // 본인 화면엔 안 보이게
            tags.put(p.getUniqueId(), d);
            return d;
        } catch (RuntimeException ex) {
            getLogger().warning("이름표 생성 실패 (" + p.getName() + "): " + ex.getMessage());
            return null;
        }
    }

    private void removeTag(UUID id) {
        TextDisplay d = tags.remove(id);
        if (d != null && d.isValid()) d.remove();
    }

    /** 지금 관리 중이 아닌 이름표 글씨를 지운다 (잔상 정리) */
    private void cleanupOrphanTags() {
        java.util.Set<UUID> live = new java.util.HashSet<>();
        for (TextDisplay d : tags.values()) if (d.isValid()) live.add(d.getUniqueId());
        live.addAll(titles.liveEntities());
        for (World w : Bukkit.getWorlds())
            for (TextDisplay d : w.getEntitiesByClass(TextDisplay.class))
                if ((d.getScoreboardTags().contains(TAG) || d.getScoreboardTags().contains(Titles.TAG))
                        && !live.contains(d.getUniqueId())) d.remove();
    }

    /** 서버가 꺼질 때 못 지운 이름표 글씨 정리 */
    private void cleanupStrayTags() {
        for (World w : Bukkit.getWorlds())
            for (TextDisplay d : w.getEntitiesByClass(TextDisplay.class))
                if (d.getScoreboardTags().contains(TAG) || d.getScoreboardTags().contains(Titles.TAG)) d.remove();
    }

    private void refreshHeaders() {
        FileConfiguration c = getConfig();
        List<String> header = c.getStringList("header");
        List<String> footer = c.getStringList("footer");
        String online = String.valueOf(Bukkit.getOnlinePlayers().size());
        String max = String.valueOf(Bukkit.getMaxPlayers());
        for (Player p : Bukkit.getOnlinePlayers()) {
            String[] v = nicks.get(p.getUniqueId());
            String shown = v != null ? v[1] : p.getName();
            p.setPlayerListHeaderFooter(fill(header, p, shown, online, max), fill(footer, p, shown, online, max));
        }
    }

    private String fill(List<String> lines, Player p, String shown, String online, String max) {
        if (lines == null || lines.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i).replace("{player}", shown).replace("{name}", p.getName())
                    .replace("{online}", online).replace("{max}", max));
        }
        return color(sb.toString());
    }

    // ---------- 명령어 ----------

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (cmd.getName().equals("pnickcompat")) {
            // 예전 NickName 플러그인 명령어 그대로: /닉네임설정 <플레이어> <닉네임|삭제>
            if (a.length < 2) { s.sendMessage(color("&e/" + label + " <플레이어> <닉네임|삭제>")); return true; }
            boolean del = a.length == 2 && (a[1].equals("삭제") || a[1].equalsIgnoreCase("reset") || a[1].equalsIgnoreCase("none"));
            String[] b = new String[a.length + 1];
            b[0] = "설정";
            System.arraycopy(a, 0, b, 1, a.length);
            return onCommand(s, getCommand("pnick"), "한글닉", del ? new String[]{"해제", a[0]} : b);
        }
        if (!s.hasPermission("pokiname.admin")) {
            s.sendMessage(color("&c권한이 없어요."));
            return true;
        }
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "설정", "set" -> {
                if (a.length < 3) { usage(s, label); return true; }
                String nick = String.join(" ", java.util.Arrays.copyOfRange(a, 2, a.length));
                Player t = Bukkit.getPlayerExact(a[1]);
                UUID id; String name;
                if (t != null) { id = t.getUniqueId(); name = t.getName(); }
                else {
                    // 접속 안 했어도: 이 서버에 한 번이라도 들어온 적 있으면 설정 (다음 접속 때 적용)
                    OfflinePlayer op = findOffline(a[1]);
                    if (op == null) { s.sendMessage(color("&c" + a[1] + " 님은 이 서버에 들어온 적이 없어요. (마크닉 철자 확인)")); return true; }
                    id = op.getUniqueId(); name = op.getName() != null ? op.getName() : a[1];
                }
                nicks.put(id, new String[]{name, nick});
                saveNicks();
                if (t != null) apply(t);
                refreshHeaders();
                s.sendMessage(color("&a" + name + " &f→ &e" + nick + " &f로 설정했어요." + (t == null ? " &7(지금은 접속 안 함, 다음 접속 때 적용)" : "")));
            }
            case "해제", "remove" -> {
                if (a.length < 2) { usage(s, label); return true; }
                UUID id = findByName(a[1]);
                if (id == null) { s.sendMessage(color("&c" + a[1] + " 님은 한글닉이 없어요.")); return true; }
                nicks.remove(id);
                saveNicks();
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t != null) apply(t);
                else {
                    Team team = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(teamName(id));
                    if (team != null) team.unregister();
                }
                refreshHeaders();
                s.sendMessage(color("&a" + a[1] + " 님의 한글닉을 지웠어요."));
            }
            case "목록", "list" -> {
                if (nicks.isEmpty()) { s.sendMessage(color("&7등록된 한글닉이 없어요.")); return true; }
                s.sendMessage(color("&e한글닉 목록 (" + nicks.size() + "명)"));
                for (String[] v : nicks.values()) s.sendMessage(color("&7- &f" + v[0] + " &7→ &e" + v[1]));
            }
            case "바이옴", "biome" -> {
                if (!(s instanceof Player p)) { s.sendMessage(color("&c게임 안에서 써주세요.")); return true; }
                if (biomeName == null) { s.sendMessage(color("&c바이옴 기능이 꺼져 있어요.")); return true; }
                s.sendMessage(color("&e지금 바이옴"));
                for (String line : biomeName.debug(p)) s.sendMessage(color("&7- &f" + line));
            }
            case "순위확인", "rank" -> {
                boolean cob = a.length > 1 && (a[1].equals("코블달러") || a[1].equalsIgnoreCase("cobble"));
                Rank r = cob ? cobbleRank : moneyRank;
                if (r == null) { s.sendMessage(color("&c순위 기능이 없어요.")); return true; }
                for (String line : r.debug()) s.sendMessage(color(line));
                s.sendMessage(color("&7코블달러는 &f/" + label + " 순위확인 코블달러 &7· 1등 명령어 다시 실행은 &f/" + label + " 순위적용"));
            }
            case "순위적용", "rankapply" -> {
                boolean cob = a.length > 1 && (a[1].equals("코블달러") || a[1].equalsIgnoreCase("cobble"));
                Rank r = cob ? cobbleRank : moneyRank;
                if (r == null) { s.sendMessage(color("&c순위 기능이 없어요.")); return true; }
                r.refresh();
                String err = r.forceFirst();
                if (err != null) { s.sendMessage(color("&c" + err)); return true; }
                for (String line : r.debug()) s.sendMessage(color(line));
            }
            case "가져오기", "import" -> {
                boolean ow = a.length > 1 && a[1].equals("덮어쓰기");
                int n = importNickNamePlugin(ow);
                if (n < 0) { s.sendMessage(color("&cplugins/NickName/config.yml 이 없어요.")); return true; }
                for (Player p : Bukkit.getOnlinePlayers()) apply(p);
                refreshHeaders();
                s.sendMessage(color("&aNickName 플러그인에서 " + n + "명 가져왔어요." + (ow ? "" : " &7(이미 한글닉 있는 사람은 그대로, 바꾸려면 /한글닉 가져오기 덮어쓰기)")));
            }
            case "리로드", "reload" -> {
                reloadConfig();
                warnConfigError(s);
                loadNicks();
                titles.load();
                titles.removeAll();
                if (town != null && !town.connected()) town.connect();
                if (moneyRank != null) moneyRank.start();
                if (cobbleRank != null) cobbleRank.start();
                if (biomeName != null) biomeName.start();
                for (Player p : Bukkit.getOnlinePlayers()) apply(p);
                refreshHeaders();
                s.sendMessage(color("&a설정을 다시 불러왔어요."));
            }
            default -> usage(s, label);
        }
        return true;
    }

    /** 서버에 한 번이라도 들어온 플레이어를 이름으로 찾기 (대소문자 무시). 모장에 묻지 않음 */
    private OfflinePlayer findOffline(String name) {
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (op.getName() != null && op.getName().equalsIgnoreCase(name)) return op;
        }
        return null;
    }

    private void usage(CommandSender s, String label) {
        s.sendMessage(color("&e/" + label + " 설정 <마크닉> <한글닉> &7- 한글닉 지정 (접속 안 해도 됨)"));
        s.sendMessage(color("&e/" + label + " 해제 <마크닉> &7- 한글닉 지우기"));
        s.sendMessage(color("&e/" + label + " 목록 &7- 등록된 한글닉 보기"));
        s.sendMessage(color("&e/" + label + " 가져오기 [덮어쓰기] &7- 예전 NickName 플러그인 닉네임 가져오기"));
        s.sendMessage(color("&e/" + label + " 바이옴 &7- 지금 바이옴이 어떻게 읽히는지 (한글 이름 확인용)"));
        s.sendMessage(color("&e/" + label + " 순위확인 [코블달러] &7- 순위가 어떻게 계산되는지·1등 NPC 명령어 결과"));
        s.sendMessage(color("&e/" + label + " 순위적용 [코블달러] &7- 지금 1등으로 NPC 명령어 바로 다시 실행"));
        s.sendMessage(color("&e/" + label + " 리로드 &7- config.yml 다시 불러오기"));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (!s.hasPermission("pokiname.admin")) return out;
        if (a.length == 1) {
            for (String o : new String[]{"설정", "해제", "목록", "바이옴", "리로드"}) if (o.startsWith(a[0])) out.add(o);
        } else if (a.length == 2) {
            String sub = a[0].toLowerCase(Locale.ROOT);
            if (sub.equals("설정") || sub.equals("set")) {
                for (Player p : Bukkit.getOnlinePlayers())
                    if (p.getName().toLowerCase(Locale.ROOT).startsWith(a[1].toLowerCase(Locale.ROOT))) out.add(p.getName());
            } else if (sub.equals("해제") || sub.equals("remove")) {
                for (String[] v : nicks.values())
                    if (v[0].toLowerCase(Locale.ROOT).startsWith(a[1].toLowerCase(Locale.ROOT))) out.add(v[0]);
            }
        }
        return out;
    }

    // ---------- 다른 곳에서 쓰는 한글닉 조회 ----------

    /** UUID 로 한글닉 찾기. 없으면 fallback(보통 마크닉) */
    String nickOf(UUID id, String fallback) {
        String[] v = nicks.get(id);
        return v != null ? v[1] : fallback;
    }

    /** 마크닉으로 한글닉 찾기 (접속 안 해도 됨). 없으면 마크닉 그대로 */
    String nickByName(String name) {
        UUID id = findByName(name);
        return id != null ? nicks.get(id)[1] : name;
    }

    MoneyRank moneyRank() {
        return moneyRank;
    }

    CobbleRank cobbleRank() {
        return cobbleRank;
    }

    BiomeName biomeName() {
        return biomeName;
    }

    Titles titles() {
        return titles;
    }

    /** 한글닉(색 코드 빼고, 대소문자 무시)이 같은 사람들의 마크닉 */
    List<String> namesForNick(String nick) {
        List<String> out = new ArrayList<>();
        String want = nick.trim();
        if (want.isEmpty()) return out;
        for (String[] v : nicks.values())
            if (stripColor(v[1]).trim().equalsIgnoreCase(want)) out.add(v[0]);
        return out;
    }

    /** 등록된 한글닉 전부 (색 코드 뺀 것) */
    List<String> allNicks() {
        List<String> out = new ArrayList<>();
        for (String[] v : nicks.values()) out.add(stripColor(v[1]).trim());
        return out;
    }

    // ---------- 저장 ----------

    private UUID findByName(String name) {
        for (Map.Entry<UUID, String[]> e : nicks.entrySet())
            if (e.getValue()[0].equalsIgnoreCase(name)) return e.getKey();
        return null;
    }

    /**
     * 예전 NickName 플러그인(plugins/NickName/config.yml 의 nicknames: UUID → 닉) 을 한글닉으로 가져옴.
     * overwrite=false 면 이미 한글닉이 있는 사람은 건너뜀. 반환: 가져온 수 (파일 없으면 -1)
     */
    int importNickNamePlugin(boolean overwrite) {
        File f = new File(getDataFolder().getParentFile(), "NickName/config.yml");
        if (!f.exists()) return -1;
        ConfigurationSection sec = YamlConfiguration.loadConfiguration(f).getConfigurationSection("nicknames");
        if (sec == null) return 0;
        int n = 0, skip = 0;
        for (String key : sec.getKeys(false)) {
            String nick = sec.getString(key);
            if (nick == null || nick.isBlank()) continue;
            UUID id;
            try { id = UUID.fromString(key); } catch (IllegalArgumentException e) { continue; }
            if (nicks.containsKey(id) && !overwrite) { skip++; continue; }
            String name = Bukkit.getOfflinePlayer(id).getName();
            nicks.put(id, new String[]{name == null ? "?" : name, nick.trim()});
            n++;
        }
        if (n > 0) saveNicks();
        getLogger().info("NickName 플러그인 닉네임 " + n + "개 가져옴" + (skip > 0 ? " (이미 한글닉 있어서 건너뜀 " + skip + ")" : ""));
        return n;
    }

    private void loadNicks() {
        nicks.clear();
        if (!dataFile.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection sec = y.getConfigurationSection("players");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            try {
                ConfigurationSection ps = sec.getConfigurationSection(key);
                if (ps == null || ps.getString("nick") == null) continue;
                String name = ps.getString("name");
                nicks.put(UUID.fromString(key), new String[]{name == null ? "?" : name, ps.getString("nick")});
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void saveNicks() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, String[]> e : nicks.entrySet()) {
            y.set("players." + e.getKey() + ".name", e.getValue()[0]);
            y.set("players." + e.getKey() + ".nick", e.getValue()[1]);
        }
        try {
            getDataFolder().mkdirs();
            y.save(dataFile);
        } catch (IOException ex) {
            getLogger().warning("nicknames.yml 저장 실패: " + ex.getMessage());
        }
    }

    // ---------- 유틸 ----------

    private static String teamName(UUID id) {
        return TEAM_PREFIX + id.toString().replace("-", "").substring(0, 13);
    }

    /** 색 코드(&a, &#RRGGBB, §a) 빼기 */
    static String stripColor(String s) {
        if (s == null) return "";
        return ChatColor.stripColor(color(s));
    }

    /** &a 같은 색 코드와 &#RRGGBB 헥스 색을 마크 색 코드로 바꾼다. */
    static String color(String s) {
        if (s == null) return "";
        Matcher m = HEX.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            StringBuilder rep = new StringBuilder("§x");
            for (char ch : m.group(1).toLowerCase(Locale.ROOT).toCharArray()) rep.append('§').append(ch);
            m.appendReplacement(sb, Matcher.quoteReplacement(rep.toString()));
        }
        m.appendTail(sb);
        char[] b = sb.toString().toCharArray();
        for (int i = 0; i < b.length - 1; i++) {
            if (b[i] == '&' && "0123456789AaBbCcDdEeFfKkLlMmNnOoRr".indexOf(b[i + 1]) > -1) {
                b[i] = '§';
                b[i + 1] = Character.toLowerCase(b[i + 1]);
            }
        }
        return new String(b);
    }
}
