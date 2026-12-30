package ec.amaicoin.economy.profitability.application;

import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.economy.AppSetting;
import ec.amaicoin.domain.repository.economy.AppSettingRepository;
import ec.amaicoin.mail.event.PaymentAccountMail;
import ec.amaicoin.web.error.ApiException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los parámetros del negocio (RF-OPE-02.8). La base comprueba su tipo, su rango y los que dependen entre sí, rechaza los
 * bloqueados, exige un ingreso reciente y el PIN para los que mueven dinero o seguridad, y anota cada cambio en la bitácora.
 */
@Service
@DbRetry
@Transactional
public class SettingsService {

    /** A dónde transfieren todos: además de lo que la base exige para cambiarlo, aquí se avisa por correo. */
    private static final Map<String, String> CUENTA_DE_PAGOS = Map.of(
            "deuna_phone", "el celular", "deuna_qr_url", "la imagen del QR", "deuna_account_name", "el nombre");

    private final AppSettingRepository parametros;
    private final CommonDb db;
    private final ApplicationEventPublisher eventos;

    public SettingsService(AppSettingRepository parametros, CommonDb db, ApplicationEventPublisher eventos) {
        this.parametros = parametros;
        this.db = db;
        this.eventos = eventos;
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
        String nuevo = valor.strip();
        if (CUENTA_DE_PAGOS.containsKey(clave) && !nuevo.equals(visto)) {
            avisar(CUENTA_DE_PAGOS.get(clave), nuevo);
        }
        parametro.setValue(nuevo);
        return SettingInfo.of(parametros.save(parametro));
    }

    /** Los correos salen solo si el cambio se confirma. */
    private void avisar(String dato, String nuevo) {
        List<CommonDb.AlertRecipient> administradores = db.adminAlertRecipients();
        String quien = administradores.stream().filter(CommonDb.AlertRecipient::isActor).map(CommonDb.AlertRecipient::fullName)
                .findFirst().orElse("Alguien");
        administradores.forEach(admin ->
                eventos.publishEvent(new PaymentAccountMail(admin.email(), admin.fullName(), quien, dato, nuevo)));
    }
}
