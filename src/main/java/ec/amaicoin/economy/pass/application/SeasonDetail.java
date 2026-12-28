package ec.amaicoin.economy.pass.application;

import ec.amaicoin.domain.entity.economy.PassLevel;
import ec.amaicoin.domain.entity.economy.PassMission;
import ec.amaicoin.domain.entity.economy.PassReward;
import ec.amaicoin.domain.enums.PassTrack;
import java.util.List;

/** Una temporada con sus niveles, tal como se editan. */
public record SeasonDetail(SeasonSummary season, List<Level> levels) {

    public record Level(int level, PassLevelData data) {
    }

    static Level level(PassLevel nivel, List<PassMission> misiones, List<PassReward> premios) {
        int numero = nivel.getLevel();
        return new Level(numero, new PassLevelData(nivel.getMissionsRequired(),
                misiones.stream().filter(mision -> mision.getLevel() == numero).map(PassMissionData::of).toList(),
                premio(premios, numero, PassTrack.FREE), premio(premios, numero, PassTrack.PREMIUM)));
    }

    private static PassRewardData premio(List<PassReward> premios, int nivel, PassTrack pista) {
        return premios.stream().filter(premio -> premio.getLevel() == nivel && premio.getTrack() == pista).findFirst()
                .map(PassRewardData::of).orElse(null);
    }
}
