package org.bugfield.client;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/**
 * The app's plain-Java parts, run on a desktop JVM: java -cp <classes> org.bugfield.client.Tests
 * (no test library: each case is a method; a failed check stops it and is counted).
 */
public final class Tests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory(Path.of(args.length > 0 ? args[0] : "."), "tests");
        locales = Path.of(args.length > 1 ? args[1] : "app/out/locales");
        Texts.use(realCatalog(java.util.Locale.ENGLISH, new ArrayList<>()));
        run("the app's catalog files read whole, with no id twice", Tests::catalogFilesRead);
        run("every text the app shows is in English", Tests::catalogHasEveryText);
        run("messages fill in their values", Tests::catalogFills);
        run("choices pick by number, plural category or word, else the default", Tests::catalogChoices);
        run("a message missing in the player's language comes from English", Tests::catalogFallsBack);
        run("the player's language: full tag, script, region, language, English", Tests::catalogLanguageOrder);
        run("messages that do not read are named, the rest kept", Tests::catalogProblems);
        run("multi-line choices from the launcher read as one message", Tests::catalogLauncherChoice);
        run("addresses read as host[:port]", Tests::addressesRead);
        run("bad addresses are refused", Tests::badAddresses);
        run("local addresses are this device and private networks only", Tests::localAddresses);
        run("the kit's server list", Tests::kitList);
        run("without a server list in the kit, Bugfield's own server", Tests::defaultKit);
        run("added servers follow the kit's, once each", Tests::addedServers);
        run("the kit may give a server the game's own login", Tests::kitLogins);
        run("added servers are saved with their login; plain ones are the Bugfield login", Tests::addedLogins);
        run("the add texts", Tests::addTexts);
        run("Add: a bad address, a listed server, the game login at once, or asked first", Tests::addServerSteps);
        run("the card's text and buttons stay readable, light and dark (4.5:1)", Tests::paletteContrast);
        run("a stored login reads back, a damaged one does not", Tests::storedLogin);
        run("accounts side by side: set, switch, log out, forget", Tests::loginList);
        run("stored account lists read back; damaged entries dropped", Tests::storedLoginList);
        run("JSON strings are escaped", Tests::jsonQuote);
        run("the game's login answer has the SDK's fields", Tests::loginAnswer);
        run("the payment answer refuses", Tests::payAnswer);
        run("JSON reads every kind of value", Tests::jsonReads);
        run("bad JSON is refused", Tests::jsonRefused);
        run("every refusal code has the launcher's text", Tests::refusalTexts);
        run("the login form: filled in, and the password twice when registering", Tests::loginFormChecks);
        run("the Change password form: filled in, the new password twice", Tests::changeFormChecks);
        run("the relay closes connections before a server is chosen", Tests::relayClosedBeforeChoice);
        run("the relay passes bytes both ways, a lot of them", Tests::relayPasses);
        run("the relay closes the game's side when the server is down", Tests::relayServerDown);
        run("a new server choice applies to new connections", Tests::relayRepointed);
        run("the app's version reads as a whole number from 1, else 0", Tests::appVersions);
        run("the update list is on the update host's own address", Tests::updateListUrls);
        run("an update list reads only with every field right", Tests::updateLists);
        run("only a newer version is offered", Tests::updateOnlyNewer);
        run("the update check: dispatch, then the update host's list", Tests::updateChecks);
        run("an update downloads whole and checked", Tests::updateDownloads);
        run("a damaged, short, cut-off or missing update leaves nothing behind", Tests::updateDownloadFailures);
        run("the downloaded APK must carry the offered version", Tests::updateApkVersion);
        run("plain HTTP answers: lengths, limits, cut-offs", Tests::fetchBodies);
        run("the list of game files reads whole or not at all", Tests::gameFileLists);
        run("game files download into the game's cache, only those missing", Tests::gameFilesDownload);
        run("a game file that fails is tried again, then named", Tests::gameFilesFail);
        run("after the game's own update, only what its newer list names counts", Tests::gameFilesUpdated);
        run("a stopped download keeps what arrived and goes on from there", Tests::gameFilesStop);
        run("sizes as players read them", Tests::sizes);
        withTls(tmp, "the account service: log in, play, log out", Tests::accountFlow);
        withTls(tmp, "changing the password sends both and brings the new login", Tests::accountChangePassword);
        withTls(tmp, "refusals come back with their codes", Tests::accountRefusals);
        withTls(tmp, "a redirect is not followed", Tests::accountRedirect);
        withTls(tmp, "an answer too long or not JSON is a bad reply", Tests::accountBadReplies);
        withTls(tmp, "an update host over HTTPS: the local certificate for local hosts only, no redirect", Tests::updateOverTls);
        withTls(tmp, "without the local certificate the server is not trusted", Tests::accountUntrusted);
        run("the card scales with the screen, within limits", Tests::scales);
        run("the background covers the screen and keeps its top", Tests::covers);
        run("the background is decoded and kept no bigger than the screen needs", Tests::decodeSizes);
        run("the dispatch names the service port, or none", Tests::servicePorts);
        run("a server takes the Bugfield login only with an account service", Tests::serverLogins);
        run("the game login texts", Tests::gameLoginTexts);
        run("an unreachable dispatch is unreachable", Tests::dispatchDown);
        run("the dispatch's raw answers: only whole, sized HTTP answers count", Tests::rawAnswers);
        System.out.println(passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    interface Case {
        void run() throws Exception;
    }

    private static void run(String name, Case c) {
        try {
            c.run();
            passed++;
            System.out.println("ok   " + name);
        } catch (Throwable t) {
            failed++;
            System.out.println("FAIL " + name + ": " + t);
        }
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void eq(Object got, Object want, String what) {
        if (got == null ? want != null : !got.equals(want)) throw new AssertionError(what + ": got " + got + ", want " + want);
    }

    // ---- the catalog ----

    private static Path locales;

    /** The catalog as the build ships it: every language folder's .ftl files. */
    private static Catalog realCatalog(java.util.Locale locale, List<String> problems) throws IOException {
        Map<String, List<String>> sources = new java.util.HashMap<>();
        try (var dirs = Files.list(locales)) {
            for (Path dir : (Iterable<Path>) dirs::iterator) {
                List<String> files = new ArrayList<>();
                for (String f : new String[] {"launcher.ftl", "app.ftl"}) {
                    Path p = dir.resolve(f);
                    if (Files.exists(p)) files.add(Files.readString(p));
                }
                sources.put(dir.getFileName().toString(), files);
            }
        }
        return Catalog.of(sources, locale, Catalog.ENGLISH_PLURALS, problems);
    }

    private static Catalog catalog(java.util.Locale locale, String[][] sources, List<String> problems) {
        Map<String, List<String>> m = new java.util.LinkedHashMap<>();
        for (String[] s : sources) m.computeIfAbsent(s[0], k -> new ArrayList<>()).add(s[1]);
        return Catalog.of(m, locale, Catalog.ENGLISH_PLURALS, problems);
    }

    static void catalogFilesRead() throws IOException {
        List<String> problems = new ArrayList<>();
        Catalog c = realCatalog(java.util.Locale.ENGLISH, problems);
        eq(problems, List.of(), "problems");
        check(Files.exists(locales.resolve("en/launcher.ftl")), "the launcher's English file is shipped");
        check(Files.exists(locales.resolve("en/app.ftl")), "the app's English file is shipped");
        eq(c.format("start-starting"), "Starting…", "a launcher message");
        eq(c.format("app-start"), "Start", "an app message");
    }

    static void catalogHasEveryText() throws IOException {
        Catalog c = realCatalog(java.util.Locale.ENGLISH, new ArrayList<>());
        for (String id : Texts.IDS) check(c.has(id), id + " is missing");
        eq(Texts.logOutOf("miya"), "Log out of miya", "with a name");
        eq(Texts.reopenFor("Bugfield"),
                "The game is already connected to its server. Bugfield will close: open it again to play on Bugfield.",
                "with a server");
        eq(Texts.unreachable("timed out"), "The server could not be reached: timed out", "with a detail");
        eq(Texts.signedInAs("a_b"), "Signed in as a_b", "signed in");
        eq(Texts.starting(), "Starting…", "the start screen's word");
    }

    static void catalogFills() {
        Catalog c = catalog(java.util.Locale.ENGLISH, new String[][] {{"en",
                "plain = { $text }\n"
                + "two = { $a } and { $b }\n"
                + "quoted = \"{ $host }\" is not a host.\n"
                + "literal = Braces: { \"{\" } and { \"}\" }\n"
                + "spaced =   leading spaces go\n"}}, new ArrayList<>());
        eq(c.format("plain", "text", "x"), "x", "one value");
        eq(c.format("two", "a", 1, "b", "z"), "1 and z", "two values, a number among them");
        eq(c.format("two", "b", "z", "a", 1), "1 and z", "values in any order");
        eq(c.format("quoted", "host", "a b"), "\"a b\" is not a host.", "quotes around a value");
        eq(c.format("literal"), "Braces: { and }", "string literals");
        eq(c.format("spaced"), "leading spaces go", "leading spaces");
        eq(c.format("two", "a", 1), "1 and {$b}", "a missing value shows its name");
        eq(c.format("nope"), "nope", "an unknown message is its id");
    }

    static void catalogChoices() {
        Catalog c = catalog(java.util.Locale.ENGLISH, new String[][] {{"en",
                "files = { $n ->\n    [0] no files\n    [one] one file\n   *[other] { $n } files\n}\n"
                + "theme = { $t ->\n    [dark] Dark\n   *[light] Light\n}\n"}}, new ArrayList<>());
        eq(c.format("files", "n", 0), "no files", "an exact number first");
        eq(c.format("files", "n", 1), "one file", "plural one");
        eq(c.format("files", "n", 2), "2 files", "plural other, with the value");
        eq(c.format("files", "n", 1000L), "1000 files", "a long");
        eq(c.format("files"), "{$n} files", "no value: the default");
        eq(c.format("theme", "t", "dark"), "Dark", "a word");
        eq(c.format("theme", "t", "blue"), "Light", "an unknown word: the default");
        Catalog few = Catalog.of(Map.of("xx", List.of("n = { $n ->\n [few] few\n *[other] other\n}\n")),
                java.util.Locale.forLanguageTag("xx"), (lang, n) -> n < 5 ? "few" : "other", new ArrayList<>());
        eq(few.format("n", "n", 3), "few", "the language's own categories");
        eq(few.format("n", "n", 7), "other", "the language's own categories, other");
    }

    static void catalogFallsBack() {
        String[][] src = {
            {"en", "a = A\nb = B { $x }\n"},
            {"id", "a = A-id\n"},
        };
        Catalog id = catalog(java.util.Locale.forLanguageTag("id-ID"), src, new ArrayList<>());
        eq(id.language(), "id", "the player's language");
        eq(id.format("a"), "A-id", "translated");
        eq(id.format("b", "x", 2), "B 2", "missing in id: English");
        Catalog fr = catalog(java.util.Locale.FRENCH, src, new ArrayList<>());
        eq(fr.language(), "en", "no French: English");
        eq(fr.format("a"), "A", "English");
    }

    static void catalogLanguageOrder() {
        List<String> have = List.of("en", "zh-Hans", "zh-TW", "zh", "pt");
        eq(Catalog.order(have, java.util.Locale.forLanguageTag("zh-Hans-CN")), List.of("zh-Hans", "zh", "en"), "script first");
        eq(Catalog.order(have, java.util.Locale.forLanguageTag("zh-TW")), List.of("zh-TW", "zh", "en"), "region");
        eq(Catalog.order(have, java.util.Locale.forLanguageTag("pt-BR")), List.of("pt", "en"), "language alone");
        eq(Catalog.order(have, java.util.Locale.forLanguageTag("ja-JP")), List.of("en"), "none: English");
        eq(Catalog.order(have, java.util.Locale.ENGLISH), List.of("en"), "English once");
        for (String[] renamed : new String[][] {{"id-ID", "id"}, {"he-IL", "he"}, {"yi-001", "yi"}}) {
            eq(Catalog.order(List.of("en", renamed[1]), java.util.Locale.forLanguageTag(renamed[0])),
                    List.of(renamed[1], "en"), "a language whose code changed");
        }
        eq(Catalog.order(List.of("EN", "Zh-hans"), java.util.Locale.forLanguageTag("zh-Hans")), List.of("Zh-hans", "en"),
                "tags match whatever their case; English added");
    }

    static void catalogProblems() {
        List<String> problems = new ArrayList<>();
        Catalog c = catalog(java.util.Locale.ENGLISH, new String[][] {{"en",
                "# a comment\n## a group\n\n"
                + "good = Good\n"
                + "no-close = { $x\n"
                + "no-default = { $n ->\n [one] one\n [other] other\n}\n"
                + "two-defaults = { $n ->\n *[one] one\n *[other] other\n}\n"
                + "term = { -brand }\n"
                + "stray = a } here\n"
                + "1bad = starts with a digit\n"
                + "good = Again\n"
                + "after = After\n"}}, problems);
        eq(c.format("good"), "Again", "the later of two");
        eq(c.format("after"), "After", "messages after bad ones still read");
        for (String bad : new String[] {"no-close", "no-default", "two-defaults", "term", "stray"}) {
            eq(c.format(bad), bad, bad + " left out");
            check(problems.stream().anyMatch(p -> p.contains(bad)), bad + " named");
        }
        check(problems.stream().anyMatch(p -> p.contains("line")), "a line that is no message is named");
        check(problems.stream().anyMatch(p -> p.contains("good is there twice")), "an id twice is named");
    }

    static void catalogLauncherChoice() throws IOException {
        Catalog c = realCatalog(java.util.Locale.ENGLISH, new ArrayList<>());
        eq(c.format("import-done", "files", 1, "values", 1),
                "Imported from the Steam game: one settings file and one setting.", "one and one");
        eq(c.format("import-done", "files", 3, "values", 20),
                "Imported from the Steam game: 3 settings files and 20 settings.", "many");
        eq(c.format("status-downloading", "done", "1 MB", "total", "2 MB", "percent", 50),
                "Downloading 1 MB of 2 MB (50%)", "the line after a choice-free message");
    }

    // ---- addresses ----

    static void addressesRead() {
        Address a = Address.parse("play.bugfield.org");
        eq(a.host, "play.bugfield.org", "host");
        eq(a.port, Address.DEFAULT_PORT, "default port");
        eq(a.toString(), "play.bugfield.org", "shown without the default port");
        Address b = Address.parse("  Example.ORG:20000 ");
        eq(b.host, "example.org", "lower case, trimmed");
        eq(b.port, 20000, "port");
        eq(b.toString(), "example.org:20000", "shown with its port");
        eq(Address.parse("127.0.0.1:18881").toString(), "127.0.0.1", "the default port written out");
        eq(Address.parse("a:1").port, 1, "lowest port");
        eq(Address.parse("a:65535").port, 65535, "highest port");
        eq(Address.parse("x.y"), Address.parse("X.Y:18881"), "equal addresses");
        eq(Address.parse("1.2.3.4").dispatchUrl(), "http://1.2.3.4:18881", "dispatch URL");
        String longest = String.join(".", "a".repeat(63), "b".repeat(63), "c".repeat(63), "d".repeat(61));
        eq(longest.length(), Address.MAX_LENGTH, "test name length");
        check(Address.parse(longest) != null, "253 characters");
    }

    static void badAddresses() {
        for (String bad : new String[] {null, "", "   ", "a:", "a:0", "a:65536", "a:99999", "a:-1", "a:1x", "a:123456",
                ":18881", "a b", "a_b.org", "-a.org", "a-.org", ".a", "a.", "a..b", "http://a", "a/b", "a:1:2",
                "ä.org", "a".repeat(64) + ".org", "a.".repeat(127) + "ab"}) {
            check(Address.parse(bad) == null, "refused: " + bad);
        }
    }

    static void localAddresses() {
        for (String local : new String[] {"127.0.0.1", "127.9.9.9", "localhost", "10.0.0.1", "172.16.0.1", "172.31.255.255",
                "192.168.1.5", "169.254.0.1"}) {
            check(Address.parse(local).isLocal(), "local: " + local);
        }
        for (String far : new String[] {"8.8.8.8", "172.15.0.1", "172.32.0.1", "192.169.0.1", "11.0.0.1", "play.bugfield.org",
                "127.0.0.1.example.org", "localhost.org", "1.2.3"}) {
            check(!Address.parse(far).isLocal(), "not local: " + far);
        }
    }

    // ---- servers ----

    static void kitList() {
        List<String> problems = new ArrayList<>();
        List<Server> s = Server.parseKit(String.join("\n",
                "# the servers", "", "Bugfield|Global|play.bugfield.org",
                "Local|Global|127.0.0.1:18881", "broken line", "No address|Global|", "Bad|Global|a b",
                "|Global|x.org", "Twice|Global|play.bugfield.org:18881", "N".repeat(41) + "|R|y.org",
                "Name|" + "R".repeat(25) + "|z.org", "Exact|" + "R".repeat(24) + "|" + "w.org", "Extra|R|v.org|more"), problems);
        eq(s.size(), 3, "servers read");
        eq(s.get(0).name, "Bugfield", "first name");
        eq(s.get(0).region, "Global", "region");
        eq(s.get(1).address, Address.parse("127.0.0.1"), "second address");
        eq(s.get(2).name, "Exact", "a 24-character region is fine");
        check(!s.get(0).added, "kit servers are not added ones");
        eq(problems.size(), 8, "problems named: " + problems);
        check(problems.get(0).startsWith("line 5:"), "line numbers count comments and blanks: " + problems.get(0));
        check(problems.toString().contains("listed twice"), "the duplicate is named");
        eq(Server.parseKit("", new ArrayList<>()).size(), 0, "an empty kit");
    }

    static void defaultKit() {
        List<String> problems = new ArrayList<>();
        List<Server> s = Server.kitOrDefault(null, problems);
        eq(s.size(), 1, "one server");
        eq(s.get(0).name, "Bugfield", "name");
        eq(s.get(0).region, "Global", "region");
        eq(s.get(0).address, Address.parse("play.bugfield.org:18881"), "the game server, at the dispatch's port");
        eq(s.get(0).login, ServerLogin.BUGFIELD, "with the Bugfield login");
        check(!s.get(0).added, "a kit server, not an added one");
        check(problems.isEmpty(), "the default reads cleanly: " + problems);
        List<Server> own = Server.kitOrDefault("Other|Global|other.org", problems);
        eq(own.size(), 1, "a kit's own list replaces the default");
        eq(own.get(0).name, "Other", "the kit's server");
        eq(Server.kitOrDefault("", problems).size(), 0, "an empty list in the kit stays empty");
        eq(Server.kitOrDefault("# nothing yet\n", problems).size(), 0, "so does one of comments only");
        eq(Server.withAdded(Server.kitOrDefault(null, problems), Arrays.asList("play.bugfield.org", "127.0.0.1:18881")).size(), 2,
                "adding the default's own address adds nothing");
    }

    static void addedServers() {
        List<Server> kit = Server.parseKit("A|R|a.org\nB|R|b.org:20000", new ArrayList<>());
        List<Server> all = Server.withAdded(kit, Arrays.asList("c.org", "a.org:18881", "not an address", "b.org:20000", "c.org", "D.org:1"));
        eq(all.size(), 4, "kit + new ones, no repeats: " + all.size());
        eq(all.get(2).name, "c.org", "added servers are named by their address");
        check(all.get(2).added, "marked added");
        eq(all.get(3).address, Address.parse("d.org:1"), "kept in the order added");
        eq(all.get(3).region, "", "no region");
    }

    static void kitLogins() {
        List<String> problems = new ArrayList<>();
        List<Server> s = Server.parseKit(String.join("\n",
                "Plain|R|a.org", "Own|R|b.org|game", "Named|R|c.org|bugfield", " Spaced |R|d.org| game ",
                "Wrong|R|e.org|steam", "Upper|R|f.org|Game", "Empty|R|g.org|"), problems);
        eq(s.size(), 4, "servers read: " + problems);
        eq(s.get(0).login, ServerLogin.BUGFIELD, "the Bugfield login unless the kit says otherwise");
        eq(s.get(1).login, ServerLogin.GAME, "|game");
        eq(s.get(2).login, ServerLogin.BUGFIELD, "|bugfield");
        eq(s.get(3).login, ServerLogin.GAME, "spaces around it");
        eq(problems.size(), 3, "an unknown login is a problem: " + problems);
    }

    static void addedLogins() {
        Address a = Address.parse("a.org:1"), b = Address.parse("b.org");
        eq(Server.saved(a, ServerLogin.BUGFIELD), "a.org:1", "the Bugfield login: the plain address");
        eq(Server.saved(b, ServerLogin.GAME), "b.org|game", "the game's own: marked (the default port left out)");
        eq(Server.savedAddress("b.org:18881|game"), b, "an entry's address");
        eq(Server.savedAddress("a.org:1"), a, "a plain entry's address");
        eq(Server.savedAddress("not an address|game"), null, "one that does not read");
        List<Server> all = Server.withAdded(new ArrayList<>(), Arrays.asList(
                "a.org:1", "b.org|game", "c.org|steam", "d.org|", "b.org:18881", "e.org:2|bugfield"));
        eq(all.size(), 3, "unknown logins skipped, repeats too");
        eq(all.get(0).login, ServerLogin.BUGFIELD, "saved before the choice: the Bugfield login");
        eq(all.get(1).login, ServerLogin.GAME, "saved with the game's own");
        eq(all.get(1).name, "b.org", "named by the address, not the mark");
        eq(all.get(2).login, ServerLogin.BUGFIELD, "|bugfield");
        // A kit server keeps its login whatever an added entry says.
        List<Server> kit = Server.parseKit("K|R|k.org", new ArrayList<>());
        List<Server> mixed = Server.withAdded(kit, Arrays.asList("k.org:18881|game"));
        eq(mixed.size(), 1, "the kit's");
        eq(mixed.get(0).login, ServerLogin.BUGFIELD, "the kit decides");
    }

    static void addTexts() {
        eq(Texts.addServerTitle(), "Add a server by address", "the form's title, as the PC launcher's");
        eq(Texts.add(), "Add", "its button");
        eq(Texts.useBugfieldLogin(), "Use Bugfield Login System", "the checkbox");
        eq(Texts.addChecking(), "Checking the server…", "while asking");
        eq(Texts.noBugfieldLogin(),
                "This server does not support the Bugfield login. Untick “Use Bugfield Login System” to add it with the game's own login.",
                "refused");
        eq(Texts.removeServer("other.org:20000"), "Remove other.org:20000?", "the remove question names the server");
        eq(Texts.remove(), "Remove", "and its button");
        eq(Texts.closeBugfield(), "Close Bugfield", "the switch question's button");
    }

    static void addServerSteps() {
        List<Server> listed = Server.withAdded(Server.kitOrDefault(null, new ArrayList<>()),
                Arrays.asList("127.0.0.1:18881", "other.org:20000|game"));
        // An address that does not read is refused, ticked or not, and nothing is asked.
        for (String bad : new String[] {"", "   ", "a b", "host:", "host:0", "host:65536", "x".repeat(Address.MAX_LENGTH + 1)}) {
            for (boolean tick : new boolean[] {true, false}) {
                AddServer a = AddServer.of(bad, listed, tick);
                eq(a.step, AddServer.Step.BAD_ADDRESS, "refused: '" + bad + "'");
                check(a.address == null && a.listed == null, "nothing read: '" + bad + "'");
            }
        }
        // A listed server is chosen, however it is written and whatever the box says.
        String[][] same = {{"play.bugfield.org", "Bugfield"}, {"PLAY.bugfield.org:18881", "Bugfield"},
                {" 127.0.0.1:18881 ", "127.0.0.1"}, {"127.0.0.1", "127.0.0.1"}, {"other.org:20000", "other.org:20000"}};
        for (String[] s : same) {
            for (boolean tick : new boolean[] {true, false}) {
                AddServer a = AddServer.of(s[0], listed, tick);
                eq(a.step, AddServer.Step.LISTED, "listed: " + s[0]);
                eq(a.listed.name, s[1], "the listed server: " + s[0]);
            }
        }
        check(AddServer.of("other.org:20000", listed, true).listed.login == ServerLogin.GAME,
                "a listed server keeps its own login, even with the box ticked");
        // A new one: added at once unticked, asked first ticked.
        AddServer game = AddServer.of("new.org", listed, false);
        eq(game.step, AddServer.Step.ADD_GAME, "unticked: added with the game's own login");
        eq(game.address, Address.parse("new.org:18881"), "at the address typed");
        AddServer check = AddServer.of("new.org:20001", listed, true);
        eq(check.step, AddServer.Step.CHECK, "ticked: the server is asked first");
        eq(check.address, Address.parse("new.org:20001"), "the address asked");
        check(check.listed == null, "not a listed one");
        eq(AddServer.of("other.org:20001", listed, true).step, AddServer.Step.CHECK, "another port is another server");
        eq(AddServer.of("new.org", new ArrayList<>(), true).step, AddServer.Step.CHECK, "with nothing listed too");
        // After the check.
        check(AddServer.refusal(ServerLogin.BUGFIELD) == null, "the Bugfield login: added");
        eq(AddServer.refusal(ServerLogin.GAME), Texts.noBugfieldLogin(), "no account service: refused with why");
    }

    static void paletteContrast() {
        // The formula against known pairs.
        check(Math.abs(Palette.contrast(0xFF000000, 0xFFFFFFFF) - 21) < 1e-9, "black on white is 21:1");
        check(Math.abs(Palette.contrast(0xFF777777, 0xFF777777) - 1) < 1e-9, "a colour on itself is 1:1");
        check(Math.abs(Palette.contrast(0xFF767676, 0xFFFFFFFF) - 4.54) < 0.01, "#767676 on white is 4.54:1");
        eq(Palette.contrast(0xFF006A6E, 0xFFFFFFFF), Palette.contrast(0xFFFFFFFF, 0xFF006A6E), "either order");
        for (boolean dark : new boolean[] {false, true}) {
            Palette p = new Palette(dark);
            String mode = dark ? "dark: " : "light: ";
            int[][] pairs = {
                {p.onPrimary, p.primary}, // A filled button's label
                {p.primary, p.card}, // Links, the tick, the menus' accent rows
                {p.ink, p.card}, {p.muted, p.card}, {p.error, p.card}, // The card's text
                {p.ink, p.field}, {p.muted, p.field}, // Typed text and hints in fields
            };
            String[] what = {"button label", "link", "text", "muted text", "error", "typed text", "hint"};
            for (int i = 0; i < pairs.length; i++) {
                double c = Palette.contrast(pairs[i][0], pairs[i][1]);
                check(c >= 4.5, mode + what[i] + " " + String.format("%.2f", c) + ":1");
            }
        }
        check(new Palette(false).primary != new Palette(true).primary, "each mode has its own primary");
    }

    static void storedLogin() {
        Login l = new Login("1000002", "kai", "dev-token");
        Login back = Login.read(l.store());
        eq(back.uid, "1000002", "uid");
        eq(back.name, "kai", "name");
        eq(back.device, "dev-token", "device");
        for (String bad : new String[] {null, "", "1\n2", "1\n2\n3\n4", "\nname\ndevice", "1\n\ndevice", "1\nname\n"}) {
            check(Login.read(bad) == null, "refused: " + bad);
        }
    }

    static void loginList() {
        Logins l = Logins.empty();
        check(l.current() == null && l.all().isEmpty(), "none at first");
        Login ren = new Login("4", "ren", "d-ren"), kai = new Login("1", "kai", "d-kai");
        check(l.set(ren) == null, "a new account replaces nothing");
        check(l.set(kai) == null, "nor a second");
        eq(l.current().name, "kai", "the last logged in is current");
        eq(l.all().size(), 2, "side by side");
        eq(l.all().get(1).name, "ren", "then the one before");
        check(l.switchTo("4"), "switch to ren");
        eq(l.current().name, "ren", "ren current");
        eq(l.all().get(1).name, "kai", "kai next");
        check(!l.switchTo("99"), "an account not here");
        eq(l.current().name, "ren", "unchanged by it");
        Login again = new Login("1", "kai", "d-kai-2");
        Login replaced = l.set(again);
        eq(replaced.device, "d-kai", "the same account's old login handed back to log out");
        eq(l.all().size(), 2, "still two accounts");
        eq(l.current().device, "d-kai-2", "the new login current");
        check(l.set(new Login("1", "kai", "d-kai-2")) == null, "the same login again: nothing to log out");
        eq(l.removeCurrent().name, "kai", "log out the current one");
        eq(l.current().name, "ren", "the one used before becomes current");
        check(l.forget("nope") == null, "forgetting an unknown device");
        eq(l.forget("d-ren").name, "ren", "forget by device");
        check(l.current() == null, "none left");
        check(l.removeCurrent() == null, "nothing to log out");
    }

    static void storedLoginList() {
        Logins l = Logins.empty();
        l.set(new Login("4", "ren", "d1"));
        l.set(new Login("1", "kai", "d2"));
        Logins back = Logins.read(l.store());
        eq(back.all().size(), 2, "both back");
        eq(back.current().name, "kai", "the current one first");
        eq(back.all().get(1).device, "d1", "devices kept");
        eq(Logins.read("4\nren\nd1").current().name, "ren", "one login, as an earlier build stored it");
        eq(Logins.read("").all().size(), 0, "empty");
        eq(Logins.read(null).all().size(), 0, "missing");
        eq(Logins.read("4\nren\nd1\n\nbroken\n\n1\nkai\nd2").all().size(), 2, "a damaged entry dropped, the rest kept");
        eq(Logins.read("4\nren\nd1\n\n4\nren\nd9").all().size(), 1, "an account twice: the first kept");
        eq(Logins.empty().store(), "", "nothing stored for none");
    }

    // ---- JSON ----

    static void jsonQuote() {
        eq(Json.quote("plain"), "\"plain\"", "plain");
        eq(Json.quote("a\"b\\c"), "\"a\\\"b\\\\c\"", "quote and backslash");
        eq(Json.quote("\n\r\t\u0001"), "\"\\n\\r\\t\\u0001\"", "control characters");
        eq(Json.quote("名前"), "\"名前\"", "other scripts as is");
        eq(JsonReader.parse(Json.quote("x\"\\\n\u0007y")), "x\"\\\n\u0007y", "reads back");
    }

    static void loginAnswer() {
        Map<String, Object> m = JsonReader.object(Json.loginSuccess(new Session("1000002", "kai\"ya", "tok")));
        eq(m.keySet().toString(), "[displayUid, isGuest, isNewUser, isPreReg, openType, token, uid, userName]", "the SDK's fields, its order");
        eq(m.get("uid"), "1000002", "uid");
        eq(m.get("displayUid"), "1000002", "shown uid");
        eq(m.get("userName"), "kai\"ya", "name, escaped");
        eq(m.get("token"), "tok", "token");
        eq(m.get("isGuest"), Boolean.FALSE, "never a guest");
        eq(m.get("openType"), "8", "the official account login's kind");
    }

    static void payAnswer() {
        Map<String, Object> m = JsonReader.object(Json.payFailed(null));
        eq(m.get("orderId"), "", "no order");
        eq(m.get("orderNo"), "", "no order number");
        check(m.containsKey("extraParam"), "the SDK's fields");
    }

    @SuppressWarnings("unchecked")
    static void jsonReads() {
        Map<String, Object> m = JsonReader.object(" {\"a\": [1, -2.5, 3e2, true, false, null, \"s\\u00e9\\/\"], \"b\": {\"c\": {}}, \"d\": []} ");
        List<Object> a = (List<Object>) m.get("a");
        eq(a.get(0), 1.0, "integer");
        eq(a.get(1), -2.5, "negative fraction");
        eq(a.get(2), 300.0, "exponent");
        eq(a.get(3), Boolean.TRUE, "true");
        eq(a.get(4), Boolean.FALSE, "false");
        check(a.get(5) == null && a.size() == 7, "null kept in place");
        eq(a.get(6), "sé/", "escapes");
        eq(((Map<String, Object>) m.get("b")).get("c"), new java.util.LinkedHashMap<>(), "empty object");
        eq(m.get("d"), new ArrayList<>(), "empty array");
        String deep = "[".repeat(JsonReader.MAX_DEPTH) + "]".repeat(JsonReader.MAX_DEPTH);
        check(JsonReader.parse(deep) instanceof List, "64 levels");
    }

    static void jsonRefused() {
        String tooDeep = "[".repeat(JsonReader.MAX_DEPTH + 2) + "]".repeat(JsonReader.MAX_DEPTH + 2);
        for (String bad : new String[] {"", " ", "{", "}", "{\"a\"}", "{\"a\":}", "{\"a\":1,}", "[1,]", "[1 2]", "{a:1}",
                "\"open", "\"bad \\x escape\"", "\"\\u12\"", "\"\\u12zz\"", "\"tab\there\"", "tru", "nul", "-", "1 2",
                "{} {}", "{\"a\":1}x", tooDeep}) {
            try {
                JsonReader.parse(bad);
                throw new AssertionError("read: " + bad);
            } catch (IllegalArgumentException expected) {
            }
        }
        try {
            JsonReader.object("[1]");
            throw new AssertionError("an array is not an object");
        } catch (IllegalArgumentException expected) {
        }
    }

    static void refusalTexts() {
        String[][] want = {
            {"wrong-login", "The account name or password is wrong."},
            {"wrong-password", "The current password is wrong."},
            {"no-password", "This account has no password yet: ask the server's owner to set one."},
            {"name-taken", "That account name is taken."},
            {"bad-name", "Use 3 to 24 letters, digits, _, - or ., starting with a letter or digit."},
            {"bad-password", "Use 8 to 128 characters, other than your account name."},
            {"too-many-attempts", "Too many tries. Wait a few minutes, then try again."},
            {"busy", "The server is busy. Try again in a moment."},
            {"bad-device", "You were logged out. Log in again."},
            {"something-new", "The server could not do that. Try again later."},
        };
        for (String[] w : want) eq(new AccountError(AccountError.Kind.REFUSED, w[0]).text(), w[1], w[0]);
        check(new AccountError(AccountError.Kind.REFUSED, "bad-device").loggedOut(), "bad-device logs out");
        check(!new AccountError(AccountError.Kind.REFUSED, "wrong-login").loggedOut(), "others do not");
        check(!new AccountError(AccountError.Kind.UNREACHABLE, "bad-device").loggedOut(), "only a refusal does");
        eq(new AccountError(AccountError.Kind.UNREACHABLE, "timed out").text(), "The server could not be reached: timed out", "unreachable");
        eq(new AccountError(AccountError.Kind.NO_SERVICE, "").text(), Texts.noService(), "no service");
        eq(new AccountError(AccountError.Kind.BAD_REPLY, "x").text(), Texts.badReply(), "bad reply");
    }

    static void loginFormChecks() {
        eq(FormCheck.login(false, "kai", "a long secret", ""), null, "logging in asks no repeat");
        eq(FormCheck.login(false, "kai", "a long secret", "anything"), null, "nor looks at one");
        for (String[] c : new String[][] {{"", "a long secret"}, {"kai", ""}, {"", ""}}) {
            eq(FormCheck.login(false, c[0], c[1], c[1]), "Enter your account name and password.", "log in: " + c[0] + "/" + c[1]);
        }
        String fill = "Enter an account name, and the password twice.";
        eq(FormCheck.login(true, "kai", "a long secret", ""), fill, "no repeat");
        eq(FormCheck.login(true, "", "a long secret", "a long secret"), fill, "no name");
        eq(FormCheck.login(true, "kai", "", ""), fill, "no password");
        String differ = "The two passwords are not the same.";
        for (String repeat : new String[] {"a long secreT", "a long secret ", " a long secret", "another"}) {
            eq(FormCheck.login(true, "kai", "a long secret", repeat), differ, "repeat " + repeat);
        }
        eq(FormCheck.login(true, "kai", "a long secret", "a long secret"), null, "the same twice");
        eq(FormCheck.login(true, "kai", "short", "short"), null, "the length is the server's to judge");
    }

    static void changeFormChecks() {
        String fill = "Enter your current password, and the new one twice.";
        for (String[] c : new String[][] {{"", "new secret", "new secret"}, {"old secret", "", "new secret"},
                {"old secret", "new secret", ""}, {"", "", ""}}) {
            eq(FormCheck.change(c[0], c[1], c[2]), fill, String.join("/", c));
        }
        String differ = "The two passwords are not the same.";
        for (String repeat : new String[] {"new secreT", "new secret ", "old secret"}) {
            eq(FormCheck.change("old secret", "new secret", repeat), differ, "repeat " + repeat);
        }
        eq(FormCheck.change("old secret", "new secret", "new secret"), null, "the new one twice");
        eq(FormCheck.change("old secret", "old secret", "old secret"), null, "the same again is the server's to allow");
        eq(FormCheck.change("old secret", "short", "short"), null, "the length is the server's to judge");
    }

    static void scales() {
        eq(Scale.unit(400), 1f, "the design screen");
        eq(Scale.unit(360), 0.9f, "a phone in landscape");
        eq(Scale.unit(600), 1.5f, "a small tablet");
        eq(Scale.unit(800), Scale.MAX, "capped on large tablets");
        eq(Scale.unit(2000), Scale.MAX, "and beyond");
        eq(Scale.unit(320), Scale.MIN, "the smallest phones at the floor");
        eq(Scale.unit(100), Scale.MIN, "never below it");
        eq(Scale.unit(0), 1f, "no screen size: as designed");
        eq(Scale.unit(Float.NaN), 1f, "unreadable size: as designed");
        check(Scale.unit(500) > Scale.unit(450), "grows with the screen");
    }

    static void covers() {
        // The phone: 2000x1390 art on 2412x1080 fills the width and cuts 10% of the extra from
        // the top.
        float[] c = Scale.cover(2000, 1390, 2412, 1080);
        eq(c[0], 1.206f, "scaled to the width");
        eq(c[1], 0f, "nothing cut at the sides");
        float extra = 1390 * 1.206f - 1080;
        check(Math.abs(c[2] + extra * 0.1f) < 0.01f, "a tenth of the extra above: " + c[2]);
        check(1390 * c[0] + c[2] >= 1080 - 0.01f, "the bottom still covered");
        // A tall screen: scaled to the height, cut evenly at the sides.
        float[] t = Scale.cover(2000, 1390, 1080, 2412);
        check(Math.abs(t[0] - 2412f / 1390) < 1e-4, "scaled to the height");
        check(Math.abs(t[1] * 2 + (2000 * t[0] - 1080)) < 0.01f, "even at the sides");
        eq(t[2], 0f, "nothing cut above");
        // Exactly the art's shape: nothing cut.
        float[] e = Scale.cover(2000, 1390, 1000, 695);
        eq(e[0], 0.5f, "half size");
        check(e[1] == 0 && e[2] == 0, "nothing cut");
        check(Scale.cover(0, 1, 1, 1) == null && Scale.cover(1, 1, 1, 0) == null, "no size: no matrix");
    }

    static void decodeSizes() {
        // The phone needs more than the picture has: full size, kept as is.
        eq(Scale.sampleSize(2000, 1390, 2412, 1080), 1, "a big screen decodes all of it");
        check(Scale.keptSize(2000, 1390, 2412, 1080) == null, "and keeps it");
        // A 720p phone: no halving (1000 < 1280 wide), then scaled once to the cover size.
        eq(Scale.sampleSize(2000, 1390, 1280, 720), 1, "720p: halving would need enlarging");
        int[] k = Scale.keptSize(2000, 1390, 1280, 720);
        eq(k[0], 1280, "720p keeps the screen width");
        eq(k[1], 890, "and the height covering needs");
        // A small screen: halved while decoding, then kept.
        eq(Scale.sampleSize(2000, 1390, 800, 480), 2, "800x480: decoded at half");
        int[] s = Scale.keptSize(1000, 695, 800, 480);
        check(s[0] >= 800 && s[1] >= 480, "still covers: " + s[0] + "x" + s[1]);
        eq(Scale.sampleSize(2000, 1390, 400, 200), 4, "a quarter for a tiny view");
        // Within a tenth: kept as decoded.
        check(Scale.keptSize(2000, 1390, 1900, 1300) == null, "almost the size: kept");
        // A portrait screen: halving stops at the height.
        eq(Scale.sampleSize(2000, 1390, 720, 1600), 1, "portrait: the height decides");
        eq(Scale.sampleSize(0, 0, 10, 10), 1, "no picture size: as is");
        check(Scale.keptSize(0, 0, 10, 10) == null, "no picture size: kept");
    }

    // ---- relay ----

    /** An echo server on this machine; returns its port. */
    private static ServerSocket echo() throws IOException {
        ServerSocket s = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!s.isClosed()) {
                try {
                    Socket c = s.accept();
                    new Thread(() -> {
                        try (Socket cc = c; InputStream in = cc.getInputStream(); OutputStream out = cc.getOutputStream()) {
                            byte[] b = new byte[8192];
                            int n;
                            while ((n = in.read(b)) >= 0) out.write(b, 0, n);
                        } catch (IOException ignored) {
                        }
                    }).start();
                } catch (IOException ignored) {
                }
            }
        });
        t.setDaemon(true);
        t.start();
        return s;
    }

    private static byte[] roundTrip(int port, byte[] data) throws IOException {
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.setSoTimeout(5000);
            Thread w = new Thread(() -> {
                try {
                    s.getOutputStream().write(data);
                    s.shutdownOutput();
                } catch (IOException ignored) {
                }
            });
            w.start();
            ByteArrayOutputStream got = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            InputStream in = s.getInputStream();
            while ((n = in.read(b)) >= 0) got.write(b, 0, n);
            return got.toByteArray();
        }
    }

    static void relayClosedBeforeChoice() throws Exception {
        try (Relay r = new Relay(0); Socket s = new Socket("127.0.0.1", r.port())) {
            s.setSoTimeout(5000);
            eq(s.getInputStream().read(), -1, "closed at once");
        }
    }

    static void relayPasses() throws Exception {
        try (ServerSocket server = echo(); Relay r = new Relay(0)) {
            r.pointAt(Address.parse("127.0.0.1:" + server.getLocalPort()));
            byte[] big = new byte[3 * 1024 * 1024 + 7];
            for (int i = 0; i < big.length; i++) big[i] = (byte) (i * 31);
            check(Arrays.equals(roundTrip(r.port(), big), big), "every byte back");
            check(Arrays.equals(roundTrip(r.port(), "GET / HTTP/1.1\r\n\r\n".getBytes()), "GET / HTTP/1.1\r\n\r\n".getBytes()), "a second connection");
            eq(roundTrip(r.port(), new byte[0]).length, 0, "an empty connection ends cleanly");
        }
    }

    static void relayServerDown() throws Exception {
        int dead;
        try (ServerSocket gone = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            dead = gone.getLocalPort();
        }
        try (Relay r = new Relay(0); Socket s = new Socket("127.0.0.1", r.port())) {
            r.pointAt(Address.parse("127.0.0.1:" + dead));
            s.setSoTimeout(5000);
            Socket s2 = new Socket("127.0.0.1", r.port());
            s2.setSoTimeout(5000);
            eq(s2.getInputStream().read(), -1, "closed when the server refuses");
            s2.close();
        }
    }

    static void relayRepointed() throws Exception {
        try (ServerSocket one = echo(); ServerSocket two = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")); Relay r = new Relay(0)) {
            r.pointAt(Address.parse("127.0.0.1:" + one.getLocalPort()));
            Socket first = new Socket("127.0.0.1", r.port());
            first.setSoTimeout(5000);
            first.getOutputStream().write('x');
            eq(first.getInputStream().read(), (int) 'x', "first connection to the first server");
            r.pointAt(Address.parse("127.0.0.1:" + two.getLocalPort()));
            two.setSoTimeout(5000);
            Socket second = new Socket("127.0.0.1", r.port());
            Socket arrived = two.accept();
            check(arrived != null, "the new connection reaches the second server");
            first.getOutputStream().write('y');
            eq(first.getInputStream().read(), (int) 'y', "the open one stays with the first");
            first.close();
            second.close();
            arrived.close();
        }
    }


    // ---- the game's files ----

    private static String md5(byte[] b) throws Exception {
        return Fetch.hex(java.security.MessageDigest.getInstance("MD5").digest(b));
    }

    private static byte[] filled(int size, int with) {
        byte[] b = new byte[size];
        Arrays.fill(b, (byte) with);
        return b;
    }

    /** A list of these files, and their routes on a host. */
    private static String gameList(Map<String, Object[]> routes, byte[]... files) throws Exception {
        StringBuilder s = new StringBuilder("2026-10-24-14-26-45\n");
        for (byte[] f : files) {
            s.append(md5(f)).append(' ').append(f.length).append(" 0177d19b\n");
            routes.put("/Resources/2026-10-24-14-26-45/" + md5(f) + ".bundle", new Object[] {200, f});
        }
        return s.toString();
    }

    static void gameFileLists() throws Exception {
        File dir = Files.createTempDirectory("game").toFile();
        String good = "2026-10-24-14-26-45\n" + "ab".repeat(16) + " 524941 0177d19b\n";
        List<GameFiles.Item> items = GameFiles.read(good, dir).missing();
        eq(items.size(), 1, "one file, missing");
        eq(GameFiles.size(items), 524941L, "its size");
        // The note the game writes for a file of that CRC and size.
        eq(Fetch.hex(items.get(0).info()), "080030313737643139628d02080000000000", "the cache's note");
        for (String bad : new String[] {"", "x\n", "../1\n", good + "x", good + "ab 1 00000000", good + "AB".repeat(16) + " 1 00000000",
                good + "ab".repeat(16) + " 0 00000000", good + "ab".repeat(16) + " 1 0000000", good + "../" + "ab".repeat(16) + " 1 00000000"}) {
            try {
                GameFiles.read(bad, dir);
                throw new AssertionError("read " + bad);
            } catch (IllegalArgumentException expected) {
                // Refused, as it should be.
            }
        }
    }

    static void gameFilesDownload() throws Exception {
        Map<String, Object[]> routes = new java.util.concurrent.ConcurrentHashMap<>();
        byte[][] files = new byte[20][];
        for (int i = 0; i < files.length; i++) files[i] = filled(70_000 + i, i);
        String list = gameList(routes, files);
        HttpServer h = host(routes);
        File dir = Files.createTempDirectory("game").toFile();
        try {
            GameFiles g = GameFiles.read(list, dir);
            List<GameFiles.Item> missing = g.missing();
            eq(missing.size(), 20, "all missing");
            java.util.concurrent.atomic.AtomicLong most = new java.util.concurrent.atomic.AtomicLong();
            Path newer = dir.toPath().resolve("yoo/DefaultPackage/ManifestFiles/PackageManifest_DefaultPackage.version");
            Files.createDirectories(newer.getParent());
            Files.writeString(newer, "2026-12-19-12-00-00");
            g.download(base(h) + "/Resources", null, missing, n -> most.accumulateAndGet(n, Math::max), () -> false);
            eq(most.get(), GameFiles.size(missing), "progress ends at the size");
            eq(g.missing().size(), 0, "none missing");
            String m = md5(files[3]);
            File data = new File(dir, "yoo/DefaultPackage/CacheFiles/" + m.substring(0, 2) + "/" + m + "/__data");
            check(Arrays.equals(Files.readAllBytes(data.toPath()), files[3]), "the file where the game looks");
            check(!new File(dir, "bugfield-part").exists(), "no parts left");
            check(!Files.exists(newer), "the list of an earlier update is gone");
            Files.writeString(newer, "2026-12-19-12-00-00");
            g.download(base(h) + "/Resources", null, g.missing(), n -> {}, () -> false);
            check(Files.exists(newer), "with nothing missing it stays");
            // One file is cut short and one lost its note. Only those two come again.
            Files.write(data.toPath(), new byte[] {1});
            String n = md5(files[4]);
            Files.delete(new File(dir, "yoo/DefaultPackage/CacheFiles/" + n.substring(0, 2) + "/" + n + "/__info").toPath());
            eq(g.missing().size(), 2, "the damaged two");
            g.download(base(h) + "/Resources/", null, g.missing(), x -> {}, () -> false);
            eq(g.missing().size(), 0, "whole again");
        } finally {
            h.stop(0);
        }
    }

    private static GameFiles.Problem.Kind filesProblem(GameFiles g, String host) throws Exception {
        try {
            g.download(host, null, g.missing(), x -> {}, () -> false);
        } catch (GameFiles.Problem e) {
            return e.kind;
        }
        throw new AssertionError("no problem");
    }

    static void gameFilesFail() throws Exception {
        GameFiles.retryMs = 1;
        Map<String, Object[]> routes = new java.util.concurrent.ConcurrentHashMap<>();
        byte[] file = filled(1000, 7), other = filled(1000, 8);
        String list = gameList(routes, file);
        String path = routes.keySet().iterator().next();
        HttpServer h = host(routes);
        try {
            GameFiles g = GameFiles.read(list, Files.createTempDirectory("game").toFile());
            for (Object[][] c : new Object[][][] {
                    {{404, ""}, {GameFiles.Problem.Kind.NOT_OFFERED}}, {{500, "x"}, {GameFiles.Problem.Kind.UNREACHABLE}},
                    {{200, other}, {GameFiles.Problem.Kind.DAMAGED}}, {{200, filled(999, 7)}, {GameFiles.Problem.Kind.DAMAGED}},
                    {{302, "", base(h) + "/elsewhere"}, {GameFiles.Problem.Kind.UNREACHABLE}}}) {
                routes.put(path, c[0]);
                eq(filesProblem(g, base(h) + "/Resources"), c[1][0], String.valueOf(c[0][0]));
                eq(g.missing().size(), 1, "still missing");
            }
        } finally {
            h.stop(0);
        }
        eq(filesProblem(GameFiles.read(list, Files.createTempDirectory("game").toFile()), base(h) + "/Resources"), GameFiles.Problem.Kind.UNREACHABLE, "no host");
        // It fails twice, then arrives whole. The progress does not count the failed tries.
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        HttpServer flaky = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 8);
        flaky.createContext("/", ex -> {
            byte[] b = asked.incrementAndGet() < 3 ? other : file;
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        flaky.start();
        try {
            GameFiles g = GameFiles.read(list, Files.createTempDirectory("game").toFile());
            java.util.concurrent.atomic.AtomicLong last = new java.util.concurrent.atomic.AtomicLong();
            g.download(base(flaky) + "/Resources", null, g.missing(), last::set, () -> false);
            eq(g.missing().size(), 0, "whole at the third try");
            eq(asked.get(), 3, "asked three times");
            eq(last.get(), 1000L, "counted once");
        } finally {
            flaky.stop(0);
        }
    }

    /** The game's list of these files, as its update leaves it. */
    private static void newerList(File dir, String version, byte[]... files) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(new byte[] {32, 0, 1, 2, 3});
        for (byte[] f : files) {
            b.write(new byte[] {9, 9, 9, 9, 32, 0});
            b.write(md5(f).getBytes(StandardCharsets.US_ASCII));
            b.write(new byte[] {8, 0});
            b.write("0177d19b".getBytes(StandardCharsets.US_ASCII));
            b.write(new byte[8]);
        }
        Path lists = dir.toPath().resolve("yoo/DefaultPackage/ManifestFiles");
        Files.createDirectories(lists);
        Files.write(lists.resolve("PackageManifest_DefaultPackage_" + version + ".bytes"), b.toByteArray());
        Files.writeString(lists.resolve("PackageManifest_DefaultPackage.version"), version);
    }

    static void gameFilesUpdated() throws Exception {
        Map<String, Object[]> routes = new java.util.concurrent.ConcurrentHashMap<>();
        byte[] kept = filled(1000, 1), also = filled(1001, 2), replaced = filled(1002, 3), added = filled(1003, 4);
        String list = gameList(routes, kept, also, replaced);
        HttpServer h = host(routes);
        File dir = Files.createTempDirectory("game").toFile();
        try {
            GameFiles g = GameFiles.read(list, dir);
            g.download(base(h) + "/Resources", null, g.missing(), n -> {}, () -> false);
            java.util.function.Function<byte[], File> folder = f -> {
                try {
                    return new File(dir, "yoo/DefaultPackage/CacheFiles/" + md5(f).substring(0, 2) + "/" + md5(f));
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            };
            // The game updated itself and deleted the file it replaced.
            newerList(dir, "2026-12-19-12-00-00", kept, also, added);
            check(new File(folder.apply(replaced), "__data").delete(), "deleted");
            eq(g.missing().size(), 0, "nothing to download after an update");
            // Without a finished update or a readable list, the list in the app counts.
            Path version = dir.toPath().resolve("yoo/DefaultPackage/ManifestFiles/PackageManifest_DefaultPackage.version");
            for (String other : new String[] {"2026-10-24-14-26-45", "2026-12-20-12-00-00", "../x", ""}) {
                Files.writeString(version, other);
                eq(g.missing().size(), 1, "version " + other);
            }
            newerList(dir, "2026-12-19-12-00-00", added);
            eq(g.missing().size(), 1, "a list that names none of them");
            // The cache was emptied: every file of the first list is needed, the replaced one too.
            newerList(dir, "2026-12-19-12-00-00", kept, also, added);
            check(new File(folder.apply(kept), "__data").delete(), "deleted");
            eq(g.missing().size(), 2, "the emptied and the replaced");
            g.download(base(h) + "/Resources", null, g.missing(), n -> {}, () -> false);
            check(!Files.exists(version), "back to the list in the app");
            eq(g.missing().size(), 0, "whole");
        } finally {
            h.stop(0);
        }
    }

    static void gameFilesStop() throws Exception {
        Map<String, Object[]> routes = new java.util.concurrent.ConcurrentHashMap<>();
        byte[][] files = new byte[60][];
        for (int i = 0; i < files.length; i++) files[i] = filled(50_000 + i, i);
        String list = gameList(routes, files);
        HttpServer h = host(routes);
        try {
            GameFiles g = GameFiles.read(list, Files.createTempDirectory("game").toFile());
            java.util.concurrent.atomic.AtomicLong got = new java.util.concurrent.atomic.AtomicLong();
            g.download(base(h) + "/Resources", null, g.missing(), got::set, () -> got.get() > 500_000);
            int left = g.missing().size();
            check(left > 0 && left < 60, "some arrived, some not: " + left + " left");
            g.download(base(h) + "/Resources", null, g.missing(), x -> {}, () -> false);
            eq(g.missing().size(), 0, "the rest");
        } finally {
            h.stop(0);
        }
    }

    static void sizes() {
        java.util.Locale was = java.util.Locale.getDefault();
        java.util.Locale.setDefault(java.util.Locale.ENGLISH);
        try {
            eq(Texts.bytes(2_306_000_000L), "2.3 GB", "gigabytes");
            eq(Texts.bytes(100_000_000L), "0.1 GB", "from a tenth");
            eq(Texts.bytes(45_200_000L), "46 MB", "megabytes, rounded up");
            eq(Texts.bytes(1), "1 MB", "never nothing");
            eq(Texts.bytes(0), "0 MB", "nothing");
        } finally {
            java.util.Locale.setDefault(was);
        }
    }

    // ---- app updates ----

    static void appVersions() {
        eq(AppUpdate.version("1"), 1, "1");
        eq(AppUpdate.version(" 7\n"), 7, "spaces around");
        eq(AppUpdate.version("2147483647"), Integer.MAX_VALUE, "the largest");
        for (String bad : new String[] {null, "", "0", "-3", "x", "1.5", "2147483648", "99999999999"}) {
            eq(AppUpdate.version(bad), 0, String.valueOf(bad));
        }
    }

    static void updateListUrls() throws Exception {
        eq(AppUpdate.listUrl("http://127.0.0.1:18890/Resources"), "http://127.0.0.1:18890/Apps/android/latest.json", "local");
        eq(AppUpdate.listUrl("https://updates.bugfield.org/Resources"), "https://updates.bugfield.org/Apps/android/latest.json", "hosted");
        eq(AppUpdate.listUrl("HTTPS://updates.example.org:8443/a/b?q=1"), "https://updates.example.org:8443/Apps/android/latest.json", "path and query dropped");
        eq(AppUpdate.listUrl("http://[::1]:18890/Resources"), "http://[::1]:18890/Apps/android/latest.json", "IPv6");
        for (String bad : new String[] {"ftp://x/Resources", "/Resources", "u", "", "http:///x", "file:///etc", "http://exa mple/"}) {
            try {
                AppUpdate.listUrl(bad);
                throw new AssertionError("read " + bad);
            } catch (AppUpdate.Problem e) {
                eq(e.kind, AppUpdate.Problem.Kind.BAD_REPLY, bad);
            }
        }
    }

    private static final String SHA = "ab".repeat(32);
    private static final String LIST = "http://h:1/Apps/android/latest.json";

    private static String list(Object version, Object file, Object size, Object sha) {
        StringBuilder b = new StringBuilder("{");
        String sep = "";
        for (Object[] f : new Object[][] {{"version", version}, {"file", file}, {"size", size}, {"sha256", sha}}) {
            if (f[1] == null) continue;
            b.append(sep).append(Json.quote((String) f[0])).append(':').append(f[1] instanceof String ? Json.quote((String) f[1]) : f[1]);
            sep = ",";
        }
        return b.append('}').toString();
    }

    private static AppUpdate.Problem updateProblem(Case c) {
        try {
            c.run();
        } catch (AppUpdate.Problem e) {
            return e;
        } catch (Exception e) {
            throw new AssertionError("not an update problem: " + e);
        }
        throw new AssertionError("no problem");
    }

    static void updateLists() throws Exception {
        AppUpdate.Offer o = AppUpdate.read(list(2, "bugfield-2.apk", 97007921, SHA), LIST, 1);
        eq(o.version, 2, "version");
        eq(o.url, "http://h:1/Apps/android/bugfield-2.apk", "beside the list");
        eq(o.size, 97007921L, "size");
        eq(o.sha256, SHA, "sha256");
        eq(AppUpdate.read(list(Integer.MAX_VALUE, "a.apk", AppUpdate.MAX_APK, SHA), LIST, 1).size, AppUpdate.MAX_APK, "the largest size");
        eq(AppUpdate.read(list(2, "a.apk", 1, SHA), LIST, 1).size, 1L, "the smallest size");
        Object[][] bad = {
            {0, "a.apk", 1, SHA}, {-1, "a.apk", 1, SHA}, {1.5, "a.apk", 1, SHA}, {"2", "a.apk", 1, SHA}, {null, "a.apk", 1, SHA},
            {2147483648L, "a.apk", 1, SHA},
            {2, "../a.apk", 1, SHA}, {2, "a/b.apk", 1, SHA}, {2, ".a.apk", 1, SHA}, {2, "a.zip", 1, SHA}, {2, "", 1, SHA},
            {2, null, 1, SHA}, {2, 5, 1, SHA}, {2, "a b.apk", 1, SHA},
            {2, "a.apk", 0, SHA}, {2, "a.apk", -1, SHA}, {2, "a.apk", AppUpdate.MAX_APK + 1, SHA}, {2, "a.apk", 1.5, SHA},
            {2, "a.apk", null, SHA}, {2, "a.apk", "1", SHA},
            {2, "a.apk", 1, SHA.toUpperCase()}, {2, "a.apk", 1, SHA.substring(1)}, {2, "a.apk", 1, "zz".repeat(32)},
            {2, "a.apk", 1, null},
        };
        for (Object[] b : bad) {
            String json = list(b[0], b[1], b[2], b[3]);
            eq(updateProblem(() -> AppUpdate.read(json, LIST, 1)).kind, AppUpdate.Problem.Kind.BAD_REPLY, json);
        }
        for (String json : new String[] {"", "not json", "[]", "{\"version\":2"}) {
            eq(updateProblem(() -> AppUpdate.read(json, LIST, 1)).kind, AppUpdate.Problem.Kind.BAD_REPLY, json);
        }
    }

    static void updateOnlyNewer() throws Exception {
        String two = list(2, "a.apk", 10, SHA);
        check(AppUpdate.read(two, LIST, 0) != null, "own version unknown: offered");
        check(AppUpdate.read(two, LIST, 1) != null, "older app: offered");
        check(AppUpdate.read(two, LIST, 2) == null, "the same version: not offered");
        check(AppUpdate.read(two, LIST, 3) == null, "a newer app: not offered");
        // A bad list is refused even when it would not be newer.
        eq(updateProblem(() -> AppUpdate.read(list(2, "a.apk", 0, SHA), LIST, 5)).kind, AppUpdate.Problem.Kind.BAD_REPLY, "bad and old");
    }

    /** A plain HTTP host: path -> {status, body bytes or String, Location (optional)}. */
    private static HttpServer host(Map<String, Object[]> routes) throws IOException {
        HttpServer h = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 8);
        h.createContext("/", ex -> {
            Object[] r = routes.get(ex.getRequestURI().getPath());
            if (r == null) r = new Object[] {404, ""};
            byte[] b = r[1] instanceof byte[] ? (byte[]) r[1] : ((String) r[1]).getBytes(StandardCharsets.UTF_8);
            if (r.length > 2) ex.getResponseHeaders().add("Location", (String) r[2]);
            ex.sendResponseHeaders((Integer) r[0], b.length == 0 ? -1 : b.length);
            if (b.length > 0) try (OutputStream o = ex.getResponseBody()) {
                o.write(b);
            }
            ex.close();
        });
        h.start();
        return h;
    }

    private static String base(HttpServer h) {
        return "http://127.0.0.1:" + h.getAddress().getPort();
    }

    /** A zip with the app version entry saying {@code version} (null: no such entry). */
    private static byte[] apk(String version) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(out)) {
            z.putNextEntry(new java.util.zip.ZipEntry("AndroidManifest.xml"));
            z.write(new byte[] {3, 0, 8, 0});
            z.closeEntry();
            if (version != null) {
                z.putNextEntry(new java.util.zip.ZipEntry(AppUpdate.VERSION_ENTRY));
                z.write(version.getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static String sha(byte[] b) throws Exception {
        return Fetch.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b));
    }

    static void updateChecks() throws Exception {
        Map<String, Object[]> files = new java.util.HashMap<>();
        HttpServer updates = host(files);
        try {
            String launcher = "{\"account_port\":18443,\"updates\":\"" + base(updates) + "/Resources\"}";
            HttpServer d = dispatch(200, launcher);
            try {
                Address a = Address.parse("127.0.0.1:" + d.getAddress().getPort());
                check(AppUpdate.check(a, 1, null) == null, "no list on the host: nothing offered");
                files.put("/Apps/android/latest.json", new Object[] {200, list(3, "bugfield-3.apk", 5, SHA)});
                AppUpdate.Offer o = AppUpdate.check(a, 1, null);
                eq(o.version, 3, "offered");
                eq(o.url, base(updates) + "/Apps/android/bugfield-3.apk", "from the update host");
                check(AppUpdate.check(a, 3, null) == null, "the same version: nothing");
                files.put("/Apps/android/latest.json", new Object[] {500, "oops"});
                eq(updateProblem(() -> AppUpdate.check(a, 1, null)).kind, AppUpdate.Problem.Kind.BAD_REPLY, "list 500");
                files.put("/Apps/android/latest.json", new Object[] {302, "", base(updates) + "/elsewhere.json"});
                files.put("/elsewhere.json", new Object[] {200, list(9, "x.apk", 5, SHA)});
                eq(updateProblem(() -> AppUpdate.check(a, 1, null)).kind, AppUpdate.Problem.Kind.BAD_REPLY, "a redirect is not followed");
                files.put("/Apps/android/latest.json", new Object[] {200, "x".repeat(AppUpdate.MAX_LIST + 1)});
                eq(updateProblem(() -> AppUpdate.check(a, 1, null)).kind, AppUpdate.Problem.Kind.BAD_REPLY, "a list too long");
            } finally {
                d.stop(0);
            }
            Object[][] dispatches = {
                {404, "", null}, {200, "{\"account_port\":null}", null}, {200, "{\"updates\":null}", null},
                {200, "{\"updates\":5}", AppUpdate.Problem.Kind.BAD_REPLY}, {200, "{\"updates\":\"ftp://x\"}", AppUpdate.Problem.Kind.BAD_REPLY},
                {200, "not json", AppUpdate.Problem.Kind.BAD_REPLY}, {500, "", AppUpdate.Problem.Kind.BAD_REPLY},
            };
            for (Object[] c : dispatches) {
                HttpServer h = dispatch((Integer) c[0], (String) c[1]);
                try {
                    Address a = Address.parse("127.0.0.1:" + h.getAddress().getPort());
                    if (c[2] == null) check(AppUpdate.check(a, 1, null) == null, c[0] + " " + c[1]);
                    else eq(updateProblem(() -> AppUpdate.check(a, 1, null)).kind, c[2], c[0] + " " + c[1]);
                } finally {
                    h.stop(0);
                }
            }
        } finally {
            updates.stop(0);
        }
        int port;
        try (ServerSocket gone = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = gone.getLocalPort();
        }
        Address down = Address.parse("127.0.0.1:" + port);
        eq(updateProblem(() -> AppUpdate.check(down, 1, null)).kind, AppUpdate.Problem.Kind.UNREACHABLE, "dispatch down");
        HttpServer d = dispatch(200, "{\"updates\":\"http://127.0.0.1:" + port + "/Resources\"}");
        try {
            Address a = Address.parse("127.0.0.1:" + d.getAddress().getPort());
            eq(updateProblem(() -> AppUpdate.check(a, 1, null)).kind, AppUpdate.Problem.Kind.UNREACHABLE, "update host down");
        } finally {
            d.stop(0);
        }
    }

    static void updateDownloads() throws Exception {
        byte[] file = apk("2");
        Map<String, Object[]> files = new java.util.HashMap<>();
        files.put("/Apps/android/b.apk", new Object[] {200, file});
        HttpServer h = host(files);
        Path dir = Files.createTempDirectory("update");
        try {
            AppUpdate.Offer o = new AppUpdate.Offer(2, base(h) + "/Apps/android/b.apk", file.length, sha(file));
            File dest = dir.resolve("bugfield-2.apk").toFile();
            Files.write(dest.toPath(), new byte[] {1, 2, 3});
            List<Long> heard = new ArrayList<>();
            AppUpdate.download(o, dest, null, heard::add);
            check(Arrays.equals(Files.readAllBytes(dest.toPath()), file), "the whole file, the old one replaced");
            eq(heard.get(heard.size() - 1), (long) file.length, "progress ends at the size");
            eq(AppUpdate.apkVersion(dest), 2, "its version");
            check(!new File(dest.getPath() + ".part").exists(), "no part file left");
        } finally {
            h.stop(0);
        }
    }

    static void updateDownloadFailures() throws Exception {
        byte[] file = apk("2");
        String good = sha(file);
        Map<String, Object[]> files = new java.util.HashMap<>();
        files.put("/b.apk", new Object[] {200, file});
        files.put("/moved.apk", new Object[] {301, "", "/b.apk"});
        HttpServer h = host(files);
        Path dir = Files.createTempDirectory("update");
        File dest = dir.resolve("u.apk").toFile();
        try {
            Object[][] cases = {
                {"/b.apk", file.length, "00".repeat(32), AppUpdate.Problem.Kind.BAD_FILE, "another SHA-256"},
                {"/b.apk", file.length + 1, good, AppUpdate.Problem.Kind.BAD_FILE, "another length"},
                {"/b.apk", file.length - 1, good, AppUpdate.Problem.Kind.BAD_FILE, "shorter than named"},
                {"/missing.apk", file.length, good, AppUpdate.Problem.Kind.UNREACHABLE, "404"},
                {"/moved.apk", file.length, good, AppUpdate.Problem.Kind.UNREACHABLE, "a redirect is not followed"},
            };
            for (Object[] c : cases) {
                AppUpdate.Offer o = new AppUpdate.Offer(2, base(h) + c[0], (Integer) c[1], (String) c[2]);
                eq(updateProblem(() -> AppUpdate.download(o, dest, null, n -> {})).kind, c[3], (String) c[4]);
                check(!dest.exists() && !new File(dest.getPath() + ".part").exists(), "nothing left: " + c[4]);
            }
        } finally {
            h.stop(0);
        }
        // The host says the full length, sends part of it and hangs up.
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Thread t = new Thread(() -> {
                try (Socket c = s.accept()) {
                    c.getInputStream().read(new byte[4096]);
                    c.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: " + file.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    c.getOutputStream().write(file, 0, file.length / 2);
                } catch (IOException ignored) {
                }
            });
            t.start();
            AppUpdate.Offer o = new AppUpdate.Offer(2, "http://127.0.0.1:" + s.getLocalPort() + "/b.apk", file.length, good);
            eq(updateProblem(() -> AppUpdate.download(o, dest, null, n -> {})).kind, AppUpdate.Problem.Kind.UNREACHABLE, "cut off");
            t.join();
            check(!dest.exists() && !new File(dest.getPath() + ".part").exists(), "nothing left after a cut-off");
        }
        int dead;
        try (ServerSocket gone = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            dead = gone.getLocalPort();
        }
        AppUpdate.Offer o = new AppUpdate.Offer(2, "http://127.0.0.1:" + dead + "/b.apk", file.length, good);
        eq(updateProblem(() -> AppUpdate.download(o, dest, null, n -> {})).kind, AppUpdate.Problem.Kind.UNREACHABLE, "host down");
    }

    static void updateApkVersion() throws Exception {
        Path dir = Files.createTempDirectory("update");
        Object[][] cases = {{apk("3"), 3}, {apk(" 4\n"), 4}, {apk(null), 0}, {apk("x"), 0}, {apk("1".repeat(65)), 0},
                            {"not a zip".getBytes(StandardCharsets.UTF_8), 0}};
        int i = 0;
        for (Object[] c : cases) {
            File f = dir.resolve("v" + i++ + ".apk").toFile();
            Files.write(f.toPath(), (byte[]) c[0]);
            eq(AppUpdate.apkVersion(f), c[1], "case " + i);
        }
        eq(AppUpdate.apkVersion(dir.resolve("none.apk").toFile()), 0, "no file");
        // It arrives whole, but carries another version or none: refused and removed.
        for (byte[] file : new byte[][] {apk("1"), apk("3"), apk(null), "not a zip".getBytes(StandardCharsets.UTF_8)}) {
            Map<String, Object[]> files = new java.util.HashMap<>();
            files.put("/b.apk", new Object[] {200, file});
            HttpServer h = host(files);
            try {
                File dest = dir.resolve("u.apk").toFile();
                AppUpdate.Offer o = new AppUpdate.Offer(2, base(h) + "/b.apk", file.length, sha(file));
                AppUpdate.Problem p = updateProblem(() -> AppUpdate.download(o, dest, null, n -> {}));
                eq(p.kind, AppUpdate.Problem.Kind.BAD_FILE, "another version inside");
                check(!dest.exists(), "removed");
            } finally {
                h.stop(0);
            }
        }
    }

    static void updateOverTls(Tls t) {
        try {
            String json = list(2, "b.apk", 5, SHA);
            t.answer.set(new String[] {"200", json});
            String listUrl = t.base() + "/Apps/android/latest.json";
            eq(Fetch.text(listUrl, Account.trusting(t.pem), 1024)[1], json, "trusting the local certificate");
            HttpServer d = dispatch(200, "{\"updates\":\"" + t.base() + "/Resources\"}");
            try {
                Address a = Address.parse("127.0.0.1:" + d.getAddress().getPort());
                eq(AppUpdate.check(a, 1, t.pem).version, 2, "a local update host with the kit's certificate");
                eq(t.lastPath.get(), "/Apps/android/latest.json", "the list's path");
                eq(updateProblem(() -> AppUpdate.check(a, 1, null)).kind, AppUpdate.Problem.Kind.UNREACHABLE,
                        "without the certificate the host is not trusted");
                t.answer.set(new String[] {"302", "", t.base() + "/other.json"});
                eq(updateProblem(() -> AppUpdate.check(a, 1, t.pem)).kind, AppUpdate.Problem.Kind.BAD_REPLY, "no redirect over HTTPS");
                // A file that arrives whole over HTTPS but is no APK of ours.
                t.answer.set(new String[] {"200", "hello"});
                File dest = Files.createTempDirectory("update").resolve("u.apk").toFile();
                AppUpdate.Offer o = new AppUpdate.Offer(2, t.base() + "/b.apk", 5, sha("hello".getBytes(StandardCharsets.UTF_8)));
                eq(updateProblem(() -> AppUpdate.download(o, dest, t.pem, n -> {})).kind, AppUpdate.Problem.Kind.BAD_FILE, "not our APK");
                check(!dest.exists(), "removed");
            } finally {
                d.stop(0);
            }
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    static void fetchBodies() throws Exception {
        Object[][] cases = {
            // Each: the head, the body sent, the most allowed, and the body or error wanted.
            {"HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\n", "hello", 5, "hello"},
            {"HTTP/1.1 200 OK\r\ncontent-length: 5\r\n\r\n", "hello and more", 100, "hello"},
            {"HTTP/1.1 200 OK\r\n\r\n", "hello", 100, "no length"},
            {"HTTP/1.1 404 Not Found\r\n\r\n", "gone", 100, "gone"},
            {"HTTP/1.1 200 OK\r\nContent-Length: 6\r\n\r\n", "hello!", 5, "answer too long"},
            {"HTTP/1.1 200 OK\r\nContent-Length: 9\r\n\r\n", "hello", 100, "answer cut off"},
            {"HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n", "5\r\nhello\r\n0\r\n\r\n", 100, "chunked"},
            {"HTTP/1.1 200 OK\r\nContent-Length: -1\r\n\r\n", "", 100, "length -1"},
            {"HTTP/1.1 200 OK\r\nContent-Length: x\r\n\r\n", "", 100, "length x"},
            {"SSH-2.0-x\r\n\r\n", "", 100, "not HTTP"},
            {"HTTP/1.1 abc\r\n\r\n", "", 100, "status abc"},
        };
        for (Object[] c : cases) {
            try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                Thread t = new Thread(() -> {
                    try (Socket conn = s.accept()) {
                        conn.getInputStream().read(new byte[4096]);
                        conn.getOutputStream().write(((String) c[0] + c[1]).getBytes(StandardCharsets.US_ASCII));
                    } catch (IOException ignored) {
                    }
                });
                t.start();
                String got;
                try (Fetch.Answer a = Fetch.plain("127.0.0.1", s.getLocalPort(), "/x")) {
                    got = new String(Fetch.body(a, (Integer) c[2]), StandardCharsets.UTF_8);
                } catch (Fetch.BadReply e) {
                    got = e.getMessage();
                }
                t.join();
                eq(got, c[3], ((String) c[0]).split("\r\n")[0] + " " + c[3]);
            }
        }
    }

    // ---- account service ----

    /** A stand-in account service: HTTPS on this machine with a fresh self-signed certificate
     *  for 127.0.0.1, and its PEM; each test sets how it answers. */
    static final class Tls {
        final HttpsServer server;
        final byte[] pem;
        final AtomicReference<String[]> answer = new AtomicReference<>(new String[] {"200", "{}"});
        final AtomicReference<String> lastPath = new AtomicReference<>();
        final AtomicReference<String> lastBody = new AtomicReference<>();
        final AtomicInteger requests = new AtomicInteger();

        Tls(Path dir) throws Exception {
            File ks = dir.resolve("tls-" + System.nanoTime() + ".p12").toFile();
            Process p = new ProcessBuilder("keytool", "-genkeypair", "-keystore", ks.getPath(), "-storetype", "PKCS12",
                    "-storepass", "testpass", "-keypass", "testpass", "-alias", "s", "-keyalg", "EC", "-groupname", "secp256r1",
                    "-validity", "2", "-dname", "CN=test", "-ext", "SAN=ip:127.0.0.1").redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            check(p.waitFor() == 0, "keytool");
            KeyStore store = KeyStore.getInstance("PKCS12");
            try (FileInputStream in = new FileInputStream(ks)) {
                store.load(in, "testpass".toCharArray());
            }
            pem = ("-----BEGIN CERTIFICATE-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(store.getCertificate("s").getEncoded())
                    + "\n-----END CERTIFICATE-----\n").getBytes(StandardCharsets.US_ASCII);
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(store, "testpass".toCharArray());
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(kmf.getKeyManagers(), null, null);
            server = HttpsServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 8);
            server.setHttpsConfigurator(new HttpsConfigurator(ctx));
            server.createContext("/", ex -> {
                requests.incrementAndGet();
                lastPath.set(ex.getRequestURI().getPath());
                lastBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String[] a = answer.get();
                byte[] body = a[1].getBytes(StandardCharsets.UTF_8);
                if (a.length > 2) ex.getResponseHeaders().add("Location", a[2]);
                ex.sendResponseHeaders(Integer.parseInt(a[0]), body.length == 0 ? -1 : body.length);
                if (body.length > 0) try (OutputStream o = ex.getResponseBody()) {
                    o.write(body);
                }
                ex.close();
            });
            server.start();
        }

        String base() {
            return "https://127.0.0.1:" + server.getAddress().getPort();
        }
    }

    private static void withTls(Path dir, String name, java.util.function.Consumer<Tls> body) {
        run(name, () -> {
            Tls t = new Tls(dir);
            try {
                body.accept(t);
            } finally {
                t.server.stop(0);
            }
        });
    }

    private static AccountError refusal(Case c) {
        try {
            c.run();
        } catch (AccountError e) {
            return e;
        } catch (Exception e) {
            throw new AssertionError("not an AccountError: " + e);
        }
        throw new AssertionError("no error");
    }

    static void accountFlow(Tls t) {
        try {
            Account acc = Account.at(t.base(), t.pem);
            t.answer.set(new String[] {"200", "{\"uid\":1000002,\"name\":\"kai\",\"device\":\"d1\"}"});
            Login l = acc.login("kai", "pass word\"");
            eq(t.lastPath.get(), "/account/login", "path");
            eq(JsonReader.object(t.lastBody.get()).get("password"), "pass word\"", "the password sent as typed");
            eq(l.uid, "1000002", "a numeric uid as text");
            eq(l.device, "d1", "device");
            t.answer.set(new String[] {"200", "{\"uid\":\"1000002\",\"name\":\"kai\",\"token\":\"t1\"}"});
            Session s = acc.play(l);
            eq(t.lastPath.get(), "/account/play", "path");
            eq(JsonReader.object(t.lastBody.get()).get("device"), "d1", "the device, never the password");
            check(!t.lastBody.get().contains("pass"), "no password in play");
            eq(s.token, "t1", "token");
            t.answer.set(new String[] {"200", "{\"uid\":3,\"name\":\"new\",\"device\":\"d2\"}"});
            eq(acc.register("new", "longenough").name, "new", "register");
            eq(t.lastPath.get(), "/account/register", "path");
            t.answer.set(new String[] {"200", "{}"});
            acc.logout(l);
            eq(t.lastPath.get(), "/account/logout", "path");
            t.answer.set(new String[] {"200", "{\"uid\":\"1\",\"name\":\"\",\"token\":\"t\"}"});
            eq(refusal(() -> acc.play(l)).kind, AccountError.Kind.BAD_REPLY, "an empty name is a bad reply");
            t.answer.set(new String[] {"200", "{\"uid\":1.5,\"name\":\"n\",\"token\":\"t\"}"});
            eq(refusal(() -> acc.play(l)).kind, AccountError.Kind.BAD_REPLY, "a fractional uid is a bad reply");
        } catch (AccountError e) {
            throw new AssertionError(e);
        }
    }

    static void accountChangePassword(Tls t) {
        try {
            Account acc = Account.at(t.base(), t.pem);
            Login old = new Login("1000002", "kai", "d1");
            t.answer.set(new String[] {"200", "{\"uid\":1000002,\"name\":\"kai\",\"device\":\"d2\"}"});
            Login renewed = acc.changePassword(old, " old \"secret\"", "new secret ");
            eq(t.lastPath.get(), "/account/password", "path");
            Map<String, Object> sent = JsonReader.object(t.lastBody.get());
            eq(sent.get("device"), "d1", "the old device");
            eq(sent.get("password"), " old \"secret\"", "the current password as typed");
            eq(sent.get("new_password"), "new secret ", "the new one as typed");
            eq(sent.size(), 3, "nothing else");
            eq(renewed.uid, "1000002", "the same account");
            eq(renewed.name, "kai", "name");
            eq(renewed.device, "d2", "its new device");
            for (String[] c : new String[][] {{"401", "wrong-password"}, {"422", "bad-password"},
                    {"401", "bad-device"}, {"429", "too-many-attempts"}, {"503", "busy"}}) {
                t.answer.set(new String[] {c[0], "{\"error\":\"" + c[1] + "\"}"});
                AccountError e = refusal(() -> acc.changePassword(old, "a", "b"));
                eq(e.kind, AccountError.Kind.REFUSED, c[1]);
                eq(e.code, c[1], "code");
                eq(e.loggedOut(), c[1].equals("bad-device"), c[1] + ": logged out");
            }
            for (String partial : new String[] {"{\"uid\":1,\"name\":\"n\"}", "{\"device\":\"d\"}", "{}"}) {
                t.answer.set(new String[] {"200", partial});
                eq(refusal(() -> acc.changePassword(old, "a", "b")).kind, AccountError.Kind.BAD_REPLY, partial);
            }
        } catch (AccountError e) {
            throw new AssertionError(e);
        }
    }

    static void accountRefusals(Tls t) {
        try {
            Account acc = Account.at(t.base(), t.pem);
            for (String[] c : new String[][] {{"401", "wrong-login"}, {"409", "name-taken"}, {"429", "too-many-attempts"},
                    {"503", "busy"}, {"401", "bad-device"}, {"200", "odd-but-refused"}}) {
                t.answer.set(new String[] {c[0], "{\"error\":\"" + c[1] + "\"}"});
                AccountError e = refusal(() -> acc.login("a", "b"));
                eq(e.kind, AccountError.Kind.REFUSED, c[1]);
                eq(e.code, c[1], "code");
            }
            t.answer.set(new String[] {"500", ""});
            eq(refusal(() -> acc.login("a", "b")).kind, AccountError.Kind.BAD_REPLY, "an empty 500");
        } catch (AccountError e) {
            throw new AssertionError(e);
        }
    }

    static void accountRedirect(Tls t) {
        try {
            Account acc = Account.at(t.base(), t.pem);
            for (String code : new String[] {"301", "302", "307", "308"}) {
                t.requests.set(0);
                t.answer.set(new String[] {code, "", t.base() + "/elsewhere"});
                AccountError e = refusal(() -> acc.login("a", "secret"));
                eq(e.kind, AccountError.Kind.BAD_REPLY, code);
                eq(t.requests.get(), 1, code + ": one request, the password sent nowhere else");
            }
        } catch (AccountError e) {
            throw new AssertionError(e);
        }
    }

    static void accountBadReplies(Tls t) {
        try {
            Account acc = Account.at(t.base(), t.pem);
            t.answer.set(new String[] {"200", "{\"uid\":1,\"name\":\"n\",\"device\":\"" + "x".repeat(Account.MAX_REPLY) + "\"}"});
            eq(refusal(() -> acc.login("a", "b")).kind, AccountError.Kind.UNREACHABLE, "too long: cut off");
            t.answer.set(new String[] {"200", "<html>"});
            eq(refusal(() -> acc.login("a", "b")).kind, AccountError.Kind.BAD_REPLY, "not JSON");
            t.answer.set(new String[] {"200", "[]"});
            eq(refusal(() -> acc.login("a", "b")).kind, AccountError.Kind.BAD_REPLY, "not an object");
        } catch (AccountError e) {
            throw new AssertionError(e);
        }
    }

    static void accountUntrusted(Tls t) {
        try {
            Account publicOnly = Account.at(t.base(), null);
            eq(refusal(() -> publicOnly.login("a", "b")).kind, AccountError.Kind.UNREACHABLE, "a self-signed certificate is refused");
            eq(t.lastPath.get(), null, "nothing reached the service");
            AccountError bad = refusal(() -> Account.at(t.base(), "not a certificate".getBytes()));
            eq(bad.kind, AccountError.Kind.BAD_REPLY, "an unreadable local certificate");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /** A plain HTTP dispatch answering /bugfield/launcher with {@code body}. */
    private static HttpServer dispatch(int status, String body) throws IOException {
        HttpServer h = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 4);
        h.createContext("/bugfield/launcher", ex -> {
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status, b.length == 0 ? -1 : b.length);
            if (b.length > 0) try (OutputStream o = ex.getResponseBody()) {
                o.write(b);
            }
            ex.close();
        });
        h.start();
        return h;
    }

    static void servicePorts() throws Exception {
        Object[][] cases = {
            {200, "{\"account_port\":18443,\"updates\":\"http://x/Resources\",\"events\":[]}", 18443},
            {200, "{\"account_port\":null,\"updates\":\"u\"}", 0},
            {200, "{\"updates\":\"u\"}", 0},
            {404, "", AccountError.Kind.NO_SERVICE},
            {500, "", AccountError.Kind.BAD_REPLY},
            {200, "{\"account_port\":0}", AccountError.Kind.BAD_REPLY},
            {200, "{\"account_port\":70000}", AccountError.Kind.BAD_REPLY},
            {200, "{\"account_port\":443.5}", AccountError.Kind.BAD_REPLY},
            {200, "{\"account_port\":\"443\"}", AccountError.Kind.BAD_REPLY},
            {200, "not json", AccountError.Kind.BAD_REPLY},
            {302, "", AccountError.Kind.BAD_REPLY},
        };
        for (Object[] c : cases) {
            HttpServer h = dispatch((Integer) c[0], (String) c[1]);
            try {
                Address a = Address.parse("127.0.0.1:" + h.getAddress().getPort());
                if (c[2] instanceof Integer) eq(Account.servicePort(a), c[2], (String) c[1]);
                else eq(refusal(() -> Account.servicePort(a)).kind, c[2], c[0] + " " + c[1]);
            } finally {
                h.stop(0);
            }
        }
        HttpServer none = dispatch(200, "{\"account_port\":null}");
        try {
            Address a = Address.parse("127.0.0.1:" + none.getAddress().getPort());
            eq(refusal(() -> Account.of(a, null)).kind, AccountError.Kind.NO_SERVICE, "no port: no service");
        } finally {
            none.stop(0);
        }
    }

    static void serverLogins() throws Exception {
        eq(ServerLogin.ofPort(18443), ServerLogin.BUGFIELD, "a port");
        eq(ServerLogin.ofPort(1), ServerLogin.BUGFIELD, "the lowest port");
        eq(ServerLogin.ofPort(0), ServerLogin.GAME, "no port");
        Object[][] cases = {
            {200, "{\"account_port\":18443,\"updates\":\"u\"}", ServerLogin.BUGFIELD},
            {200, "{\"account_port\":null,\"updates\":\"u\"}", ServerLogin.GAME},
            {200, "{\"updates\":\"u\"}", ServerLogin.GAME},
            // No /bugfield/launcher at all: any other OverField dispatch.
            {404, "", ServerLogin.GAME},
            // A bad answer says nothing yet.
            {500, "", AccountError.Kind.BAD_REPLY},
            {200, "not json", AccountError.Kind.BAD_REPLY},
            {200, "{\"account_port\":70000}", AccountError.Kind.BAD_REPLY},
            {302, "", AccountError.Kind.BAD_REPLY},
        };
        for (Object[] c : cases) {
            HttpServer h = dispatch((Integer) c[0], (String) c[1]);
            try {
                Address a = Address.parse("127.0.0.1:" + h.getAddress().getPort());
                if (c[2] instanceof ServerLogin) eq(ServerLogin.of(a), c[2], c[0] + " " + c[1]);
                else eq(refusal(() -> ServerLogin.of(a)).kind, c[2], c[0] + " " + c[1]);
            } finally {
                h.stop(0);
            }
        }
        int dead;
        try (ServerSocket gone = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            dead = gone.getLocalPort();
        }
        Address down = Address.parse("127.0.0.1:" + dead);
        eq(refusal(() -> ServerLogin.of(down)).kind, AccountError.Kind.UNREACHABLE, "no answer: not known");
    }

    static void gameLoginTexts() {
        eq(Texts.gameLogin(), "Game login", "the server list");
        eq(Texts.gameLoginNote(), "This server uses the game's own login.", "the card");
    }

    static void dispatchDown() throws Exception {
        int dead;
        try (ServerSocket gone = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            dead = gone.getLocalPort();
        }
        Address a = Address.parse("127.0.0.1:" + dead);
        eq(refusal(() -> Account.servicePort(a)).kind, AccountError.Kind.UNREACHABLE, "refused connection");
    }

    /** A server that reads one request and sends {@code answer} as is, then closes. */
    private static ServerSocket raw(String answer) throws IOException {
        ServerSocket s = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            try (Socket c = s.accept()) {
                InputStream in = c.getInputStream();
                StringBuilder req = new StringBuilder();
                while (!req.toString().endsWith("\r\n\r\n")) req.append((char) in.read());
                c.getOutputStream().write(answer.getBytes(StandardCharsets.ISO_8859_1));
            } catch (IOException ignored) {
            }
        });
        t.setDaemon(true);
        t.start();
        return s;
    }

    static void rawAnswers() throws Exception {
        Object[][] cases = {
            {"HTTP/1.1 200 OK\r\nContent-Length: 18\r\nConnection: keep-alive\r\n\r\n{\"account_port\":7}", 7},
            {"HTTP/1.0 200 OK\r\ncontent-length: 2\r\n\r\n{}", 0},
            {"HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n2\r\n{}\r\n0\r\n\r\n", AccountError.Kind.BAD_REPLY},
            {"HTTP/1.1 200 OK\r\n\r\n{}", AccountError.Kind.BAD_REPLY},
            {"HTTP/1.1 200 OK\r\nContent-Length: 50\r\n\r\n{}", AccountError.Kind.BAD_REPLY},
            {"HTTP/1.1 200 OK\r\nContent-Length: x\r\n\r\n{}", AccountError.Kind.BAD_REPLY},
            {"HTTP/1.1 200 OK\r\nContent-Length: 999999\r\n\r\n", AccountError.Kind.BAD_REPLY},
            {"HTTP/1.1 302 Found\r\nLocation: http://elsewhere/\r\nContent-Length: 0\r\n\r\n", AccountError.Kind.BAD_REPLY},
            {"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n", AccountError.Kind.NO_SERVICE},
            {"SSH-2.0-nope\r\n\r\n", AccountError.Kind.BAD_REPLY},
            {"HTTP/1.1 2xx OK\r\n\r\n", AccountError.Kind.BAD_REPLY},
            {"HTTP/1.1 200 OK\r\nContent-Len", AccountError.Kind.BAD_REPLY},
            {"HTTP/1.1 200 OK\r\nX: " + "y".repeat(9000) + "\r\n\r\n", AccountError.Kind.BAD_REPLY},
        };
        for (Object[] c : cases) {
            try (ServerSocket s = raw((String) c[0])) {
                Address a = Address.parse("127.0.0.1:" + s.getLocalPort());
                String what = ((String) c[0]).substring(0, Math.min(40, ((String) c[0]).length()));
                if (c[1] instanceof Integer) eq(Account.servicePort(a), c[1], what);
                else eq(refusal(() -> Account.servicePort(a)).kind, c[1], what);
            }
        }
    }
}
