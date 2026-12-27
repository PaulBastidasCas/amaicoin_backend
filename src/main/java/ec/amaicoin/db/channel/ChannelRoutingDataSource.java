package ec.amaicoin.db.channel;

import com.zaxxer.hikari.HikariDataSource;
import java.util.Map;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

/** Entrega la conexión del canal elegido en {@link DbChannel}. Al apagar la aplicación cierra los dos grupos. */
public class ChannelRoutingDataSource extends AbstractRoutingDataSource implements AutoCloseable {

    private final HikariDataSource comun;
    private final HikariDataSource administracion;

    public ChannelRoutingDataSource(HikariDataSource comun, HikariDataSource administracion) {
        this.comun = comun;
        this.administracion = administracion;
        setTargetDataSources(Map.of(DbChannel.COMMON, comun, DbChannel.ADMIN, administracion));
        setLenientFallback(false);
    }

    @Override
    protected Object determineCurrentLookupKey() {
        return DbChannel.current();
    }

    @Override
    public void close() {
        comun.close();
        administracion.close();
    }
}
