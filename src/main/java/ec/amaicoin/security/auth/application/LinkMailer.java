package ec.amaicoin.security.auth.application;

import ec.amaicoin.db.actor.TransactionActor;
import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.api.security.SecurityDb;
import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.domain.repository.security.AppUserRepository;
import ec.amaicoin.mail.event.AuthMail;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Encarga el correo de un enlace recién emitido. Va siempre al correo de la cuenta, no al que escribió quien lo pidió. */
@Component
public class LinkMailer {

    private final CommonDb db;
    private final TransactionActor actor;
    private final AppUserRepository usuarios;
    private final ApplicationEventPublisher eventos;

    public LinkMailer(CommonDb db, TransactionActor actor, AppUserRepository usuarios, ApplicationEventPublisher eventos) {
        this.db = db;
        this.actor = actor;
        this.usuarios = usuarios;
        this.eventos = eventos;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void send(AuthTokenPurpose proposito, SecurityDb.IssuedLink enlace) {
        actor.declare(enlace.userId());
        AppUser usuario = usuarios.findById(enlace.userId()).orElseThrow();
        eventos.publishEvent(new AuthMail(proposito, usuario.getEmail(), usuario.getFullName(), enlace.token(),
                db.intSetting("auth_token_ttl_minutes")));
    }
}
