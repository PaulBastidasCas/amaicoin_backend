package ec.amaicoin.avatar.contest.application;

import ec.amaicoin.avatar.contest.application.ContestStatus.Place;
import ec.amaicoin.avatar.contest.application.ContestStatus.VotePosition;
import ec.amaicoin.avatar.contest.infrastructure.CandidateReader;
import ec.amaicoin.avatar.contest.infrastructure.CandidateReader.Candidate;
import ec.amaicoin.avatar.wardrobe.infrastructure.AvatarLayer;
import ec.amaicoin.avatar.wardrobe.infrastructure.AvatarLayerReader;
import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.avatar.AvatarVote;
import ec.amaicoin.domain.repository.avatar.AvatarVoteRepository;
import ec.amaicoin.domain.repository.avatar.MonthlyAvatarLeaderboardRepository;
import ec.amaicoin.domain.view.avatar.MonthlyAvatarLeaderboardView;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El concurso del mejor avatar del mes (RF-AVA-02). El cierre y los premios los hace la tarea de los rankings. */
@Service
@DbRetry
@Transactional
public class ContestService {

    private static final int PUESTOS = 20;

    private final CommonDb db;
    private final AvatarVoteRepository votos;
    private final MonthlyAvatarLeaderboardRepository ranking;
    private final CandidateReader candidatos;
    private final AvatarLayerReader capas;

    public ContestService(CommonDb db, AvatarVoteRepository votos, MonthlyAvatarLeaderboardRepository ranking,
            CandidateReader candidatos, AvatarLayerReader capas) {
        this.db = db;
        this.votos = votos;
        this.ranking = ranking;
        this.candidatos = candidatos;
        this.capas = capas;
    }

    @Transactional(readOnly = true)
    public ContestStatus current(UUID userId) {
        List<UUID> votados = candidatos.findVotedBy(userId);
        List<MonthlyAvatarLeaderboardView> conElMio = ranking.findTopAndOwn(PUESTOS, userId);
        List<MonthlyAvatarLeaderboardView> primeros = conElMio.stream().limit(PUESTOS).toList();
        Map<UUID, List<AvatarLayer>> avatares =
                capas.findByUsers(primeros.stream().map(MonthlyAvatarLeaderboardView::getUserId).toList());
        List<Place> puestos = primeros.stream().map(fila -> new Place(fila.getRankPosition(), fila.getMonthlyVotes(),
                fila.getUserId().equals(userId), new ContestEntry(fila.getUserId(), fila.getPublicName(),
                        votados.contains(fila.getUserId()), avatares.get(fila.getUserId())))).toList();
        VotePosition mio = conElMio.stream().filter(fila -> fila.getUserId().equals(userId)).findFirst()
                .map(fila -> new VotePosition(fila.getRankPosition(), fila.getMonthlyVotes())).orElse(null);
        int porMes = db.intSetting("max_avatar_votes_per_month");
        return new ContestStatus(Math.max(porMes - votados.size(), 0), puestos, mio);
    }

    /** Los demás estudiantes con su avatar, para elegir por quién votar. */
    @Transactional(readOnly = true)
    public PageResponse<ContestEntry> candidates(UUID userId, Pageable pagina) {
        List<UUID> votados = candidatos.findVotedBy(userId);
        Slice<Candidate> estudiantes = candidatos.findFor(userId, pagina);
        Map<UUID, List<AvatarLayer>> avatares =
                capas.findByUsers(estudiantes.getContent().stream().map(Candidate::userId).toList());
        return PageResponse.of(estudiantes, uno -> new ContestEntry(uno.userId(), uno.publicName(),
                votados.contains(uno.userId()), avatares.get(uno.userId())));
    }

    /** Un voto no se cambia ni se retira. */
    public void vote(UUID userId, UUID candidato) {
        if (userId.equals(candidato)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SELF_VOTE", "No puedes votar por tu propio avatar");
        }
        votos.save(new AvatarVote(userId, candidato));
    }
}
