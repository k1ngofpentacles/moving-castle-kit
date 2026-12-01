package dev.movingcastle.packtest;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

/**
 * Batch filter ({@code run.py --batch a,b}): only GameTests whose batch name starts with one of the prefixes (plus the
 * static datapack checks, unless {@code --no-static}) stay registered. NeoForge registers every {@code @GameTestHolder}
 * method itself and builds the server from that list, so the list is pruned at the first datapack reload, which
 * happens inside {@code GameTestServer.create} before the server copies the list into its batches. Unselected tests
 * never reach a batch, a plot or a log line. With no {@code packtest.batch} property nothing is touched.
 */
final class PackFilter {
    private static final Logger LOG = LogUtils.getLogger();
    /** The checks that read data only and run in a second or two: they stay in every filtered run. */
    private static final Set<String> STATIC = Set.of("datapack_references", "qa_specs_valid", "qa_staging_builds");
    private static Set<String> allNames;
    private static boolean done;

    private PackFilter() {
    }

    /** Every test name the full run has, filtered or not (QaSpecTests checks its specs against this). */
    static Set<String> allTestNames() {
        if (allNames != null) {
            return allNames;
        }
        Set<String> names = new HashSet<>();
        GameTestRegistry.getAllTestFunctions().forEach(f -> names.add(shortName(f)));
        return names;
    }

    private static String shortName(TestFunction f) {
        return f.testName().substring(f.testName().lastIndexOf('.') + 1);
    }

    static void onReload(AddReloadListenerEvent event) {
        if (done) {
            return;
        }
        done = true;
        String only = System.getProperty("packtest.only", "").trim();
        if (!only.isEmpty()) {   // run.py's flaky re-run: exactly these tests, by short name, nothing else
            Set<String> want = new HashSet<>(Arrays.asList(only.split(",")));
            List<TestFunction> every = new ArrayList<>(GameTestRegistry.getAllTestFunctions());
            Set<String> names = new HashSet<>();
            every.forEach(f -> names.add(shortName(f)));
            allNames = names;
            List<TestFunction> kept = every.stream().filter(f -> want.contains(shortName(f))).toList();
            if (kept.isEmpty()) {
                LOG.error("Pack test filter: NO MATCH for test names {}", want);
                return;
            }
            GameTestRegistry.getAllTestFunctions().retainAll(new HashSet<>(kept));
            LOG.info("Pack test filter: selected {} of {} GameTests (only {})", kept.size(), every.size(), want);
            return;
        }
        String raw = System.getProperty("packtest.batch", "").trim();
        if (raw.isEmpty()) {
            return;
        }
        List<String> prefixes = Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        boolean keepStatic = !"false".equalsIgnoreCase(System.getProperty("packtest.static", "true"));
        List<TestFunction> all = new ArrayList<>(GameTestRegistry.getAllTestFunctions());
        Set<String> names = new HashSet<>();
        Set<String> batches = new TreeSet<>();
        for (TestFunction f : all) {
            names.add(shortName(f));
            batches.add(f.batchName());
        }
        allNames = names;
        int matched = 0;
        List<TestFunction> kept = new ArrayList<>();
        for (TestFunction f : all) {
            boolean match = prefixes.stream().anyMatch(f.batchName()::startsWith);
            if (match) {
                matched++;
            }
            if (match || (keepStatic && STATIC.contains(shortName(f)))) {
                kept.add(f);
            }
        }
        if (matched == 0) {
            LOG.error("Pack test filter: NO MATCH for batch prefixes {}; the batches are {}", prefixes, batches);
        }
        if (kept.isEmpty()) {   // the server refuses an empty list; keep one static check so the run still ends
            all.stream().filter(f -> STATIC.contains(shortName(f))).findFirst().ifPresent(kept::add);
        }
        GameTestRegistry.getAllTestFunctions().retainAll(new HashSet<>(kept));
        LOG.info("Pack test filter: selected {} of {} GameTests (batches {}{})", GameTestRegistry.getAllTestFunctions().size(),
                all.size(), prefixes, keepStatic ? ", plus the static checks" : ", no static checks");
    }
}
