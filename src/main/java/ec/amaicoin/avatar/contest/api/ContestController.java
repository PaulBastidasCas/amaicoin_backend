package ec.amaicoin.avatar.contest.api;

import ec.amaicoin.avatar.contest.application.ContestEntry;
import ec.amaicoin.avatar.contest.application.ContestService;
import ec.amaicoin.avatar.contest.application.ContestStatus;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/avatar-contest")
public class ContestController {

    public record Vote(@NotNull UUID userId) {
    }

    private final ContestService concurso;

    public ContestController(ContestService concurso) {
        this.concurso = concurso;
    }

    @GetMapping
    public ContestStatus current(JwtAuthenticationToken sesion) {
        return concurso.current(CurrentSession.of(sesion).userId());
    }

    @GetMapping("/candidates")
    public PageResponse<ContestEntry> candidates(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, JwtAuthenticationToken sesion) {
        return concurso.candidates(CurrentSession.of(sesion).userId(), PageResponse.request(page, size));
    }

    @PostMapping("/votes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void vote(@Valid @RequestBody Vote datos, JwtAuthenticationToken sesion) {
        concurso.vote(CurrentSession.of(sesion).userId(), datos.userId());
    }
}
