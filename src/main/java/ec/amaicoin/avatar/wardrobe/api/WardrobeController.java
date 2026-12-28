package ec.amaicoin.avatar.wardrobe.api;

import ec.amaicoin.avatar.wardrobe.application.AvatarService;
import ec.amaicoin.avatar.wardrobe.infrastructure.AvatarLayer;
import ec.amaicoin.avatar.wardrobe.infrastructure.WardrobeItem;
import ec.amaicoin.web.support.CurrentSession;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/avatar")
public class WardrobeController {

    private final AvatarService avatar;

    public WardrobeController(AvatarService avatar) {
        this.avatar = avatar;
    }

    @GetMapping
    public List<AvatarLayer> layers(JwtAuthenticationToken sesion) {
        return avatar.layers(CurrentSession.of(sesion).userId());
    }

    @GetMapping("/wardrobe")
    public List<WardrobeItem> wardrobe(JwtAuthenticationToken sesion) {
        return avatar.wardrobe(CurrentSession.of(sesion).userId());
    }

    /** Ponerse una prenda. Igual que al quitarla, responde cómo quedó el avatar. */
    @PutMapping("/items/{productId}")
    public List<AvatarLayer> equip(@PathVariable UUID productId, JwtAuthenticationToken sesion) {
        return avatar.equip(CurrentSession.of(sesion).userId(), productId);
    }

    @DeleteMapping("/items/{productId}")
    public List<AvatarLayer> unequip(@PathVariable UUID productId, JwtAuthenticationToken sesion) {
        return avatar.unequip(CurrentSession.of(sesion).userId(), productId);
    }
}
