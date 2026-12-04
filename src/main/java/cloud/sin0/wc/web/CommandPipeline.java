package cloud.sin0.wc.web;

import cloud.sin0.wc.auth.Csrf;
import cloud.sin0.wc.client.Command;
import cloud.sin0.wc.client.FormusClient;
import com.formuscmp.formus.response.ResponseResource;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.util.Fields;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The page of ANY formus-ws command, with no application code: the address names the operation, the engine runs it and the answer's
 * {@code view} names the template. A new model, command or view works by itself:
 * <ol>
 * <li>policy check ({@link AccessPolicy});</li>
 * <li>parameters: the query on GET, the body (form or JSON, CSRF checked) on POST; {@code uuid}, {@code puuid} and {@code page} also go to
 * the request's top-level fields, which is where formus-ws reads them;</li>
 * <li>JSON when the client asks for it ({@code Accept: application/json}); otherwise HTML: the template of {@code ResponseResource.getView()},
 * else the built-in {@code default/form.ftl} / {@code default/basket.ftl}, else {@code generic.ftl}.</li>
 * </ol>
 * The template receives the standard model of {@link Pages#resultModel}.
 */
public final class CommandPipeline {

    private static final Logger LOG = LoggerFactory.getLogger(CommandPipeline.class);

    private final cloud.sin0.wc.config.AppConfig cfg;
    private final Pages pages;
    private final AccessPolicy policy;

    public CommandPipeline(cloud.sin0.wc.config.AppConfig cfg, Pages pages, AccessPolicy policy) {
        this.cfg = cfg;
        this.pages = pages;
        this.policy = policy;
    }

    /** A form page posts an id twice when the address has it and the model also has it as a hidden field; a list is not an id the backend can find. */
    private static void single(Map<String, Object> params, String name) {
        if (params.get(name) instanceof List<?> l) {
            params.put(name, l.stream().map(Pages::str).filter(v -> !v.isBlank()).findFirst().orElse(""));
        }
    }

    public void run(Ctx c, Coords k) throws Exception {
        if (!policy.allows(c, k)) {
            LOG.warn("Command {} refused for {}", k.path(), c.user == null ? "anonymous" : c.user.email());
            pages.fail(c, 403, "forbidden", null);
            return;
        }
        boolean get = "GET".equals(c.method());
        if (!get && !"POST".equals(c.method())) {
            pages.methodNotAllowed(c);
            return;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        Ctx.Posted posted = null;
        if (get) {
            for (Fields.Field f : Request.extractQueryParameters(c.request)) {
                params.put(f.getName(), f.getValue());
            }
        } else {
            if (c.isMultipart()) {
                posted = c.multipart(cfg.maxUploadBytes(), cfg.maxUploadRequestBytes());
                params = posted.params();
            } else {
                params = c.params(cfg.maxBodyBytes());
            }
            if (!c.csrfOk(Pages.str(params.get(Csrf.FIELD)))) {
                if (posted != null) posted.close();
                pages.fail(c, 403, "csrf", null);
                return;
            }
        }
        params.remove(Csrf.FIELD);
        boolean wantsCsv = "csv".equalsIgnoreCase(Pages.str(params.get("format")));
        params.remove("format");
        params.remove("lang");
        single(params, "uuid");
        single(params, "puuid");
        String uuid = Pages.str(params.get("uuid")), puuid = Pages.str(params.get("puuid"));
        Integer page = null;
        if (params.containsKey("page")) {
            page = Pages.intParam(Pages.str(params.remove("page")), 1, 1, 100_000);
        }

        FormusClient.Call call = pages.call(c, new Command(k.module(), k.type(), k.name(), k.command())).target(k.module(), k.version()).params(params);
        if (!uuid.isBlank()) call.uuid(uuid);
        if (!puuid.isBlank()) call.puuid(puuid);
        if (page != null) call.page(page);
        if (posted != null) call.attach(posted.uploads());
        if (get) call.range(c.header("Range"));
        FormusClient.Answer answer;
        try {
            answer = call.executeAny();
        } finally {
            if (posted != null) posted.close();
        }
        if (answer.file() != null) {
            c.stream(answer.file());
            return;
        }
        ResponseResource r = answer.json();
        boolean failed = FormusClient.hasErrors(r);

        if (c.wantsJson()) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", !failed);
            out.put("data", Pages.dataOf(r));
            out.put("messages", Pages.messages(r));
            out.put("fieldErrors", Pages.fieldErrors(r));
            out.put("view", r.getView());
            out.put("resource", r.getResource());
            c.json(failed ? 422 : 200, out);
            return;
        }
        String fallback = failed ? "generic.ftl" : "basket".equals(k.type()) ? "default/basket.ftl" : "form".equals(k.type()) ? "default/form.ftl" : "generic.ftl";
        Map<String, Object> model = pages.resultModel(c, r, k);
        if (wantsCsv && !failed && "basket".equals(k.type()) && model.get("basketOptions") instanceof Map<?, ?> o && Boolean.TRUE.equals(o.get("exportCsv"))
                && model.get("columns") instanceof List<?> && model.get("rows") instanceof List<?>) {
            @SuppressWarnings("unchecked")
            String csv = BasketView.csv((List<Map<String, Object>>) model.get("columns"), (List<Map<String, Object>>) model.get("rows"));
            c.csv(k.name() + ".csv", csv);   // the rows of this page, with the filters of the request; only where the basket allows it
            return;
        }
        pages.page(c, failed ? 422 : 200, r, fallback, model);
    }
}
