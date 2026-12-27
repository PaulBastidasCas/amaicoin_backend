/**
 * Los 22 enumerados de PostgreSQL, con los mismos valores.
 * <p>El nombre es el del tipo sin {@code _enum}, salvo dos que se confundirían con una entidad: GameDifficulty
 * ({@code game_level_enum}) y PassMissionKind ({@code pass_mission_enum}).
 * <p>En JPQL el valor va siempre como parámetro ({@code where o.status = :status}), nunca escrito en la consulta:
 * Hibernate lo convertiría a un tipo con el nombre de la clase, que en la base no existe.
 */
package ec.amaicoin.domain.enums;
