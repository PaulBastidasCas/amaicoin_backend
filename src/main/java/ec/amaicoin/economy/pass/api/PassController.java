package ec.amaicoin.economy.pass.api;

import ec.amaicoin.economy.pass.application.PassInfo;
import ec.amaicoin.economy.pass.application.PassService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/pass")
public class PassController {

    private final PassService pase;

    public PassController(PassService pase) {
        this.pase = pase;
    }

    /** Responde 204 si no hay una temporada en curso. */
    @GetMapping
    public ResponseEntity<PassInfo> current() {
        return pase.current().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }
}
