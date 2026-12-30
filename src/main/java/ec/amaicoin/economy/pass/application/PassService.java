package ec.amaicoin.economy.pass.application;

import ec.amaicoin.db.api.economy.EconomyDb;
import ec.amaicoin.db.api.economy.PassMissionRow;
import ec.amaicoin.db.api.economy.PassRewardRow;
import ec.amaicoin.db.api.economy.PassRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.economy.PassLevel;
import ec.amaicoin.domain.enums.PassTrack;
import ec.amaicoin.domain.repository.economy.PassLevelRepository;
import ec.amaicoin.economy.pass.application.PassInfo.Mission;
import ec.amaicoin.economy.pass.application.PassInfo.Reward;
import ec.amaicoin.economy.pass.application.PassInfo.Step;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El Pase AmaiCoin del estudiante (RF-PAS-01.8). La base cuenta las misiones y entrega los premios sola, al terminar cada
 * partida y al entregar cada compra.
 */
@Service
@DbRetry
@Transactional
public class PassService {

    private final EconomyDb db;
    private final PassLevelRepository niveles;

    public PassService(EconomyDb db, PassLevelRepository niveles) {
        this.db = db;
        this.niveles = niveles;
    }

    /** Vacío si no hay una temporada en curso. */
    @Transactional(readOnly = true)
    public Optional<PassInfo> current() {
        return db.myPass().map(this::completar);
    }

    private PassInfo completar(PassRow temporada) {
        List<PassMissionRow> misiones = db.myPassMissions();
        List<PassRewardRow> premios = db.myPassRewards();
        return PassInfo.of(temporada, niveles.findBySeasonIdOrderByLevel(temporada.seasonId()).stream()
                .map(nivel -> paso(nivel, temporada, misiones, premios)).toList());
    }

    private static Step paso(PassLevel nivel, PassRow temporada, List<PassMissionRow> misiones,
            List<PassRewardRow> premios) {
        int numero = nivel.getLevel();
        return new Step(numero, nivel.getMissionsRequired(), numero <= temporada.level(),
                misiones.stream().filter(mision -> mision.level() == numero).map(Mission::of).toList(),
                premio(premios, numero, PassTrack.FREE), premio(premios, numero, PassTrack.PREMIUM));
    }

    private static Reward premio(List<PassRewardRow> premios, int nivel, PassTrack pista) {
        return premios.stream().filter(premio -> premio.level() == nivel && premio.track() == pista).findFirst()
                .map(Reward::of).orElse(null);
    }
}
