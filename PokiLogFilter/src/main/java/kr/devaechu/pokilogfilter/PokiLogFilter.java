package kr.devaechu.pokilogfilter;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import org.apache.logging.log4j.message.Message;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 서버 로그에서 필요 없는 줄 빼기.
 * log4j 루트 로거에 필터를 걸어서 콘솔·latest.log 둘 다 안 남게 함 (다른 플러그인은 안 건드림).
 */
public final class PokiLogFilter extends JavaPlugin {

    private record Rule(String name, Pattern pattern, AtomicLong count) { }

    private volatile List<Rule> rules = List.of();
    private Filter filter;

    @Override
    public void onLoad() {
        saveDefaultConfig();
        reloadRules();
        install();
    }

    @Override
    public void onEnable() {
        getLogger().info("로그 거르기 " + rules.size() + "개 켜짐");
    }

    @Override
    public void onDisable() {
        // 루트 로거 필터는 뗄 수 있는 API 가 없어서, 꺼지면 아무것도 안 거르게만 함
        rules = List.of();
    }

    private void install() {
        if (filter != null) return;
        filter = new AbstractFilter(Filter.Result.DENY, Filter.Result.NEUTRAL) {
            @Override
            public Result filter(LogEvent event) {
                return check(event.getLoggerName(), event.getMessage());
            }

            @Override
            public Result filter(Logger logger, org.apache.logging.log4j.Level level, Marker marker, Message msg, Throwable t) {
                return check(logger == null ? "" : logger.getName(), msg);
            }

            @Override
            public Result filter(Logger logger, org.apache.logging.log4j.Level level, Marker marker, Object msg, Throwable t) {
                return check(logger == null ? "" : logger.getName(), msg == null ? "" : msg.toString());
            }

            @Override
            public Result filter(Logger logger, org.apache.logging.log4j.Level level, Marker marker, String msg, Object... params) {
                return check(logger == null ? "" : logger.getName(), msg);
            }
        };
        try {
            ((Logger) LogManager.getRootLogger()).addFilter(filter);
        } catch (Throwable t) {
            getLogger().warning("로그 필터를 못 걸었어요: " + t);
        }
    }

    private Filter.Result check(String logger, Message msg) {
        return check(logger, msg == null ? "" : msg.getFormattedMessage());
    }

    private Filter.Result check(String logger, String msg) {
        List<Rule> rs = rules;
        if (rs.isEmpty() || msg == null) return Filter.Result.NEUTRAL;
        String line = (logger == null ? "" : logger) + ": " + msg;
        for (Rule r : rs) {
            if (r.pattern().matcher(line).find()) {
                r.count().incrementAndGet();
                return Filter.Result.DENY;
            }
        }
        return Filter.Result.NEUTRAL;
    }

    private void reloadRules() {
        reloadConfig();
        Map<String, AtomicLong> old = new LinkedHashMap<>();
        for (Rule r : rules) old.put(r.name(), r.count());
        List<Rule> list = new ArrayList<>();
        ConfigurationSection sec = getConfig().getConfigurationSection("rules");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection r = sec.getConfigurationSection(key);
                if (r == null || !r.getBoolean("enabled", true)) continue;
                String p = r.getString("pattern", "");
                if (p == null || p.isBlank()) continue;
                try {
                    list.add(new Rule(key, Pattern.compile(p), old.getOrDefault(key, new AtomicLong())));
                } catch (PatternSyntaxException e) {
                    getLogger().warning("규칙 " + key + " 정규식 오류: " + e.getDescription());
                }
            }
        }
        rules = List.copyOf(list);
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        String sub = args.length == 0 ? "상태" : args[0];
        if (sub.equals("리로드") || sub.equalsIgnoreCase("reload")) {
            reloadRules();
            s.sendMessage("§a[로그필터] 다시 읽음 — 켜진 규칙 " + rules.size() + "개");
            return true;
        }
        s.sendMessage("§d[로그필터] 켜진 규칙 " + rules.size() + "개 (켠 뒤로 걸러낸 줄 수)");
        for (Rule r : rules) s.sendMessage(" §7- §f" + r.name() + " §7" + r.count().get() + "줄");
        return true;
    }
}
