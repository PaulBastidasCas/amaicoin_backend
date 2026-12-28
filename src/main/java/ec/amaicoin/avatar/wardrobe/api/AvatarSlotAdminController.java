package ec.amaicoin.avatar.wardrobe.api;

import ec.amaicoin.avatar.wardrobe.application.AvatarSlotService;
import ec.amaicoin.avatar.wardrobe.application.SlotData;
import ec.amaicoin.avatar.wardrobe.application.SlotDetail;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/avatar-slots")
public class AvatarSlotAdminController {

    private final AvatarSlotService espacios;

    public AvatarSlotAdminController(AvatarSlotService espacios) {
        this.espacios = espacios;
    }

    @GetMapping
    public List<SlotDetail> list() {
        return espacios.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SlotDetail create(@Valid @RequestBody SlotData datos) {
        return espacios.create(datos);
    }

    @PutMapping("/{code}")
    public SlotDetail update(@PathVariable String code, @Valid @RequestBody SlotData datos) {
        return espacios.update(code, datos);
    }
}
