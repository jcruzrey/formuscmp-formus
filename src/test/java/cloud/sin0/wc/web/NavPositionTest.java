package cloud.sin0.wc.web;

import cloud.sin0.wc.config.AppConfig;
import cloud.sin0.wc.testing.StubFormusWs;
import cloud.sin0.wc.testing.TestHttp;

import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static cloud.sin0.wc.testing.StubFormusWs.data;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An application chooses where its menu goes: "left" draws a side menu under the top bar; the default (and any other value) keeps the pills in the top bar. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NavPositionTest {

    private static final List<NavItem> ITEMS = List.of(new NavItem("campanas", "Campañas", "Campaigns", "/c/basket/campana/1.0/nuevo"),
            new NavItem("agentes", "Agentes", "Agents", "/c/basket/agente/1.0/nuevo"),
            new NavItem("solo-admin", "Solo administración", "Admin only", "/c/basket/x/1.0/nuevo").withPermiso("admin:x:leer"));

    /** A signed-in page of the application. */
    private static Route page() {
        return c -> {
            if (!"/mine".equals(c.path())) return false;
            Map<String, Object> m = c.model();
            m.put("resource", null);
            m.put("data", Map.of());
            m.put("coords", Map.of("command", "mine"));
            m.put("buttons", List.of());
            c.html(200, "form/html/tablero.ftl", m);
            return true;
        };
    }

    static final class LeftApp implements WebClientApp {
        @Override public String home() { return "/mine"; }
        @Override public boolean protectedPath(String path) { return "/mine".equals(path); }
        @Override public List<Route> routes() { return List.of(page()); }
        @Override public List<NavItem> navigation() { return ITEMS; }
        @Override public String navPosition() { return "left"; }
    }

    static final class TopApp implements WebClientApp {
        @Override public String home() { return "/mine"; }
        @Override public boolean protectedPath(String path) { return "/mine".equals(path); }
        @Override public List<Route> routes() { return List.of(page()); }
        @Override public List<NavItem> navigation() { return ITEMS; }
    }

    StubFormusWs backend;
    Server left, top;
    String leftBase, topBase;

    private Server start(WebClientApp app) throws Exception {
        Properties p = new Properties();
        p.setProperty("fb.port", "0");
        p.setProperty("fb.devLogin", "true");
        p.setProperty("fb.microservice.url", backend.url());
        Server s = WebClientServer.build(new AppConfig(p, Map.of()), new ViewRenderer(), app);
        s.start();
        return s;
    }

    @BeforeAll
    void start() throws Exception {
        backend = new StubFormusWs();
        backend.on("usuario/identificar", rr -> data("uuid", "u1", "rol", "solicitante", "permisos", "c"));
        left = start(new LeftApp());
        top = start(new TopApp());
        leftBase = "http://localhost:" + ((ServerConnector) left.getConnectors()[0]).getLocalPort();
        topBase = "http://localhost:" + ((ServerConnector) top.getConnectors()[0]).getLocalPort();
    }

    @AfterAll
    void stop() throws Exception {
        left.stop();
        top.stop();
        backend.stop();
    }

    private String page(String base) throws Exception {
        TestHttp b = new TestHttp(base);
        String csrf = TestHttp.csrf(b.get("/login").body());
        HttpResponse<String> r = b.postForm("/auth/dev/login", Map.of("_csrf", csrf, "email", "ana@example.com", "next", ""));
        assertEquals(302, r.statusCode(), r.body());
        HttpResponse<String> p = b.get("/mine");
        assertEquals(200, p.statusCode());
        return p.body();
    }

    @Test
    void anApplicationThatAsksForTheLeftGetsASideMenuAndNoPillsInTheTopBar() throws Exception {
        String html = page(leftBase);
        assertTrue(html.contains("<aside class=\"sidenav\""), "the side menu is drawn");
        assertTrue(html.contains("class=\"with-sidenav\""), "the body tells the styles to leave room for it");
        assertFalse(html.contains("<nav class=\"nav-pills\""), "the top bar no longer carries the links");
        String side = html.substring(html.indexOf("<aside class=\"sidenav\""), html.indexOf("</aside>"));
        assertTrue(side.contains("Campañas") && side.contains("Agentes"), "the links are in the side menu");
        assertFalse(side.contains("Solo administración"), "an entry the person is not allowed to use is not offered");
        assertTrue(html.indexOf("</header>") < html.indexOf("<aside class=\"sidenav\"") && html.indexOf("<aside class=\"sidenav\"") < html.indexOf("<main>"), "under the top bar, before the content");
        assertTrue(html.contains("class=\"topbar\"") && html.contains("data-lang=\"es\"") && html.contains("avatar-btn"), "brand, language and user stay in the top bar");
    }

    @Test
    void anApplicationThatSaysNothingKeepsTheMenuInTheTopBar() throws Exception {
        String html = page(topBase);
        assertTrue(html.contains("<nav class=\"nav-pills\""), "the pills are in the top bar");
        assertFalse(html.contains("class=\"sidenav\"") || html.contains("with-sidenav"), "no side menu");
    }
}
