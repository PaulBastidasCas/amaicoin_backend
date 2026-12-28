package ec.amaicoin.gamification.ranking.infrastructure;

import ec.amaicoin.domain.enums.RankingKind;
import java.util.List;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Los podios de los últimos cierres. El nombre sale de la vista pública, que es la que cualquiera puede leer. */
@Component
public class PodiumReader {

    private static final int CIERRES = 8;
    private static final String CONSULTA = """
            SELECT c.period_start, r.rank_position AS position, pp.public_name, r.score, p.name AS reward_name,
                   r.reward_quantity, r.reward_store_coin
              FROM (SELECT id, period_start FROM ranking_closures
                     WHERE kind = ?::ranking_kind_enum AND game_code IS NOT DISTINCT FROM ?::varchar
                     ORDER BY period_start DESC LIMIT ?) c
              JOIN ranking_results r ON r.closure_id = c.id
              LEFT JOIN vw_public_profiles pp ON pp.user_id = r.user_id
              LEFT JOIN products p ON p.id = r.reward_product_id
             ORDER BY c.period_start DESC, r.rank_position""";

    private final JdbcTemplate jdbc;

    public PodiumReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param juego solo en el ranking de un juego */
    public List<PodiumRow> findLast(RankingKind tipo, String juego) {
        return jdbc.query(CONSULTA, DataClassRowMapper.newInstance(PodiumRow.class), tipo.name(), juego, CIERRES);
    }
}
