package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.DateRange;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class DateRangeTest {

    private static final LocalDate HOY = LocalDate.of(2026, 12, 28);

    @Test
    void sinFechasSonLosUltimosTreintaDias() {
        assertThat(DateRange.of(null, null, HOY)).isEqualTo(new DateRange(LocalDate.of(2026, 11, 29), HOY));
        assertThat(DateRange.of(HOY, null, HOY)).isEqualTo(new DateRange(HOY, HOY));
    }

    @Test
    void unRangoAlRevesODeMasDeUnAnioSeRechaza() {
        assertThatThrownBy(() -> DateRange.of(HOY, HOY.minusDays(1), HOY)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> DateRange.of(HOY.minusDays(366), HOY, HOY)).isInstanceOf(ApiException.class);
        assertThat(DateRange.of(HOY.minusDays(365), HOY, HOY).to()).isEqualTo(HOY);
    }
}
