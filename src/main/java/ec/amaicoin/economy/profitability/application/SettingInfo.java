package ec.amaicoin.economy.profitability.application;

import ec.amaicoin.domain.entity.economy.AppSetting;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Un parámetro del negocio. {@code type} es INT, NUMERIC, BOOL, TEXT o UUID; los números van de {@code min} a {@code max}.
 * {@code sensitive}: mueve dinero o seguridad, y cambiarlo exige un ingreso reciente y el PIN. {@code locked}: no se cambia desde
 * la aplicación.
 */
public record SettingInfo(String key, String value, String type, BigDecimal min, BigDecimal max, boolean sensitive,
        boolean locked, String description, OffsetDateTime updatedAt) {

    static SettingInfo of(AppSetting p) {
        return new SettingInfo(p.getKey(), p.getValue(), p.getValueType(), p.getMinValue(), p.getMaxValue(),
                p.isSensitive(), p.isLocked(), p.getDescription(), p.getUpdatedAt());
    }
}
