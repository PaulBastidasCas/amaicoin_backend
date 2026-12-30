package ec.amaicoin.economy.pass.application;

import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.api.economy.EconomyDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.economy.PassLevel;
import ec.amaicoin.domain.entity.economy.PassMission;
import ec.amaicoin.domain.entity.economy.PassReward;
import ec.amaicoin.domain.entity.economy.PassSeason;
import ec.amaicoin.domain.enums.PassTrack;
import ec.amaicoin.domain.repository.economy.PassLevelRepository;
import ec.amaicoin.domain.repository.economy.PassMissionRepository;
import ec.amaicoin.domain.repository.economy.PassRewardRepository;
import ec.amaicoin.domain.repository.economy.PassSeasonRepository;
import ec.amaicoin.economy.pass.infrastructure.LevelReach;
import ec.amaicoin.economy.pass.infrastructure.PassProgressReader;
import ec.amaicoin.web.error.ApiException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las temporadas del Pase (RF-PAS-01). Se preparan en borrador y se les da fecha cuando sus 10 niveles están completos.
 * Empezada una temporada, la base no deja cambiar sus premios, y sus misiones solo se hacen más fáciles.
 */
@Service
@DbRetry
@Transactional
public class PassSeasonService {

    private final EconomyDb db;
    private final CommonDb comun;
    private final PassSeasonRepository temporadas;
    private final PassLevelRepository niveles;
    private final PassMissionRepository misiones;
    private final PassRewardRepository premios;
    private final PassProgressReader avance;

    public PassSeasonService(EconomyDb db, CommonDb comun, PassSeasonRepository temporadas, PassLevelRepository niveles,
            PassMissionRepository misiones, PassRewardRepository premios, PassProgressReader avance) {
        this.db = db;
        this.comun = comun;
        this.temporadas = temporadas;
        this.niveles = niveles;
        this.misiones = misiones;
        this.premios = premios;
        this.avance = avance;
    }

    /** De la más nueva a la más antigua. */
    @Transactional(readOnly = true)
    public List<SeasonSummary> list() {
        LocalDate hoy = comun.today();
        return temporadas.findAllByOrderByNumberDesc().stream().map(una -> SeasonSummary.of(una, hoy)).toList();
    }

    @Transactional(readOnly = true)
    public SeasonDetail get(UUID id) {
        return detalle(buscar(id));
    }

    /** Hasta qué nivel llegan los estudiantes, con y sin el Pase, para calibrar las misiones. */
    @Transactional(readOnly = true)
    public List<LevelReach> progress(UUID id) {
        return avance.findBySeason(buscar(id).getNumber());
    }

    /** Nace como borrador, copiada de la última y con otra colección de prendas. */
    public SeasonDetail create(String nombre) {
        return detalle(buscar(db.createPassSeason(nombre)));
    }

    public SeasonDetail rename(UUID id, String nombre) {
        PassSeason temporada = buscar(id);
        temporada.setName(nombre.strip());
        return detalle(temporadas.save(temporada));
    }

    /** Si aún no empieza se puede mover, o quitarle la fecha con {@code inicio} vacío; en curso, solo alargar. */
    public SeasonDetail schedule(UUID id, LocalDate inicio, LocalDate fin) {
        db.schedulePassSeason(id, inicio, fin);
        return detalle(buscar(id));
    }

    /** Solo un borrador. */
    public void delete(UUID id) {
        temporadas.delete(buscar(id));
    }

    public SeasonDetail updateLevel(UUID id, int numero, PassLevelData datos) {
        PassSeason temporada = buscar(id);
        PassLevel nivel = niveles.findBySeasonIdAndLevel(id, numero)
                .orElseGet(() -> new PassLevel(id, numero, datos.missionsRequired()));
        nivel.setMissionsRequired(datos.missionsRequired());
        niveles.save(nivel);
        guardarMisiones(id, numero, datos.missions());
        guardarPremio(id, numero, PassTrack.FREE, datos.free());
        guardarPremio(id, numero, PassTrack.PREMIUM, datos.premium());
        niveles.flush();
        comun.checkDeferredRules();
        return detalle(temporada);
    }

    /** Es falso si ya tiene el Pase de esta temporada. */
    public boolean grant(UUID userId, String nota) {
        return db.grantPass(userId, nota);
    }

    private void guardarMisiones(UUID temporada, int nivel, List<PassMissionData> cambios) {
        Map<UUID, PassMission> actuales = misiones.findBySeasonIdAndLevel(temporada, nivel).stream()
                .collect(Collectors.toMap(PassMission::getId, Function.identity()));
        List<PassMission> sobrantes = new ArrayList<>(actuales.values());
        sobrantes.removeIf(mision -> cambios.stream().anyMatch(datos -> Objects.equals(datos.id(), mision.getId())));
        sobrantes.forEach(misiones::delete);
        for (int orden = 0; orden < cambios.size(); orden++) {
            PassMissionData datos = cambios.get(orden);
            PassMission mision = datos.id() == null
                    ? new PassMission(temporada, nivel, datos.title(), datos.kind(), datos.target())
                    : actuales.get(datos.id());
            if (mision == null) {
                throw new ApiException(HttpStatus.NOT_FOUND, "MISSION_NOT_FOUND", "Esa misión no es de este nivel");
            }
            mision.setTitle(datos.title().strip());
            mision.setKind(datos.kind());
            mision.setTarget(datos.target());
            mision.setGameCode(datos.gameCode());
            mision.setGameLevel(datos.gameLevel());
            mision.setProductId(datos.productId());
            mision.setMinOrderUsd(datos.minOrderUsd());
            mision.setSortOrder(orden + 1);
            misiones.save(mision);
        }
    }

    private void guardarPremio(UUID temporada, int nivel, PassTrack pista, PassRewardData datos) {
        PassReward premio = premios.findBySeasonIdAndLevelAndTrack(temporada, nivel, pista).orElse(null);
        if (datos == null) {
            if (premio != null) {
                premios.delete(premio);
            }
            return;
        }
        if (premio == null) {
            premio = new PassReward(temporada, nivel, pista);
        }
        premio.setProductId(datos.productId());
        premio.setQuantity(datos.quantity());
        premio.setStoreCoin(datos.storeCoin());
        premios.save(premio);
    }

    private PassSeason buscar(UUID id) {
        return temporadas.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "SEASON_NOT_FOUND", "Esa temporada no existe"));
    }

    private SeasonDetail detalle(PassSeason temporada) {
        UUID id = temporada.getId();
        List<PassMission> susMisiones = misiones.findBySeasonIdOrderByLevelAscSortOrderAscTitleAsc(id);
        List<PassReward> susPremios = premios.findBySeasonId(id);
        return new SeasonDetail(SeasonSummary.of(temporada, comun.today()), niveles.findBySeasonIdOrderByLevel(id).stream()
                .map(nivel -> SeasonDetail.level(nivel, susMisiones, susPremios)).toList());
    }
}
