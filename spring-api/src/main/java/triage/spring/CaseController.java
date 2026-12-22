package triage.spring;

import org.springframework.http.HttpStatus;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import triage.web.Body;
import org.springframework.web.bind.annotation.*;
import triage.model.*;
import triage.rules.Rule;
import triage.service.CaseView;
import triage.service.Summary;
import triage.service.TriageService;
import triage.service.ValidationException;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** HTTP adapter. No business rules here: every call delegates to the tested TriageService. */
@RestController
class CaseController {
    private final TriageService service;

    CaseController(TriageService service) {
        this.service = service;
    }

    // Both HTTP adapters use the same strict input validator.
    private Body parseBody(String raw) {
        try {
            var json = JsonParser.parseString(raw);
            if (!json.isJsonObject()) throw new ValidationException("Request body must be an object");
            return new Body(json.getAsJsonObject());
        } catch (JsonParseException e) {
            throw new ValidationException("Request body must be valid JSON");
        }
    }

    @GetMapping("/health")
    Map<String, String> health() {
        return Map.of("status", "ok");
    }

    @GetMapping("/queue")
    List<CaseView> queue() {
        return service.queue();
    }

    @GetMapping("/reports/summary")
    Summary summary() {
        return service.summary();
    }

    @GetMapping("/cases")
    List<CaseView> list(@RequestParam(required = false) String status,
                        @RequestParam(required = false) String route,
                        @RequestParam(required = false) String band) {
        return service.list(status, route, band);
    }

    @GetMapping("/cases/{id}")
    CaseView get(@PathVariable long id) {
        return service.get(id);
    }

    @PostMapping("/cases")
    @ResponseStatus(HttpStatus.CREATED)
    CaseView submit(@RequestBody String raw) {
        Body b = parseBody(raw);
        Application application = new Application(
                b.string("applicantRef", true), b.choice(ProductType.class, "productType", true),
                b.whole("sumAssured"), (int) b.whole("age"), b.bool("smoker"), b.decimal("bmi"),
                (int) b.whole("occupationClass"), b.bool("priorClaims"),
                b.choice(CountryRisk.class, "countryRisk", true), b.bool("pep"), b.bool("docsComplete"));
        String actor = b.string("actor", true);
        b.check();
        return service.submit(application, actor);
    }

    @PostMapping("/cases/{id}/documents")
    CaseView documents(@PathVariable long id, @RequestBody String raw) {
        Body b = parseBody(raw);
        String actor = b.string("actor", true);
        b.check();
        return service.receiveDocuments(id, actor);
    }

    @PostMapping("/cases/{id}/assign")
    CaseView assign(@PathVariable long id, @RequestBody String raw) {
        Body b = parseBody(raw);
        String who = b.string("assignee", true);
        Authority authority = b.choice(Authority.class, "authority", true);
        b.check();
        return service.assign(id, who, authority);
    }

    @PostMapping("/cases/{id}/decision")
    CaseView decide(@PathVariable long id, @RequestBody String raw) {
        Body b = parseBody(raw);
        String actor = b.string("actor", true);
        Decision decision = b.choice(Decision.class, "decision", true);
        String reason = b.string("reason", false);
        b.check();
        return service.decide(id, actor, decision, reason);
    }

    @PostMapping("/cases/{id}/override")
    CaseView override(@PathVariable long id, @RequestBody String raw) {
        Body b = parseBody(raw);
        String actor = b.string("actor", true);
        Route route = b.choice(Route.class, "route", true);
        String reason = b.string("reason", false);
        b.check();
        return service.overrideRoute(id, actor, route, reason);
    }

    @GetMapping("/rules")
    Map<String, Object> rules() {
        List<Map<String, Object>> rules = service.rules().stream().map(this::describe).toList();
        List<Map<String, Object>> routes = Arrays.stream(Route.values()).map(route -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("route", route.name());
            m.put("targetHours", route.targetHours());
            return m;
        }).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rules", rules);
        out.put("bands", Map.of("MEDIUM", 25, "HIGH", 50));
        out.put("routes", routes);
        out.put("note", "Weights and thresholds are invented for this project and are not real underwriting guidelines.");
        return out;
    }

    private Map<String, Object> describe(Rule rule) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rule.id());
        m.put("name", rule.name());
        m.put("description", rule.description());
        m.put("points", rule.points());
        m.put("forcesSeniorReview", rule.forcesSeniorReview());
        return m;
    }
}
