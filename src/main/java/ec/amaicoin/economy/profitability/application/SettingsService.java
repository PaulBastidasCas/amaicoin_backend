package ec.amaicoin.economy.profitability.application;

import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.economy.AppSetting;
import ec.amaicoin.domain.repository.economy.AppSettingRepository;
import ec.amaicoin.web.error.ApiException;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los parámetros del negocio (RF-OPE-02.8). La base comprueba su tipo, su rango y los que dependen entre sí, rechaza los
 * bloqueados y anota cada cambio en la bitácora.
 */
@Service
@DbRetry
@Transactional
public class SettingsService {

    private final AppSettingRepository parametros;

    public SettingsService(AppSettingRepository parametros) {
        this.parametros = parametros;
    }

    @Transactional(readOnly = true)
    public List<SettingInfo> list() {
        return parametros.findAllByOrderByKey().stream().map(SettingInfo::of).toList();
    }

    /** Los que cualquiera puede ver. */
    @Transactional(readOnly = true)
    public PublicConfig publicConfig() {
        return PublicConfig.of(parametros.findByKeyIn(PublicConfig.PARAMETROS).stream()
                .collect(Collectors.toMap(AppSetting::getKey, AppSetting::getValue)));
    }

    /** @param visto el valor que tenía cuando lo leyó quien lo edita, para no pisar el cambio de otro */
    public SettingInfo update(String clave, String valor, String visto) {
        AppSetting parametro = parametros.findById(clave).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "SETTING_NOT_FOUND", "Ese parámetro no existe"));
        if (!parametro.getValue().equals(visto)) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "Alguien cambió este parámetro mientras lo editabas: vuelve a cargarlo");
        }
        parametro.setValue(valor.strip());
        return SettingInfo.of(parametros.save(parametro));
    }
}
