package cloud.sin0.wc.web;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The generic view shows an answer even when its data holds objects, lists, booleans or nothing: it used to fail and say "invalid request". */
class GenericViewTest {

    @Test
    void dataWithObjectsAndListsIsShown() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("detalle", Map.of("versionpaquete", "duplicate"));
        data.put("lista", List.of("a", Map.of("n", 2)));
        data.put("si", true);
        data.put("nada", Arrays.asList((Object) null));
        data.put("texto", "<script>x</script>");
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("data", data);
        model.put("errorMessages", List.of("no"));
        model.put("lang", "es");
        StringWriter out = new StringWriter();
        new ViewRenderer().render("generic.ftl", model, out);
        String h = out.toString();
        assertTrue(h.contains("versionpaquete: duplicate"), h);
        assertTrue(h.contains("a, n: 2") && h.contains("true"), h);
        assertTrue(h.contains("&lt;script&gt;"), "data is never markup");
    }
}
