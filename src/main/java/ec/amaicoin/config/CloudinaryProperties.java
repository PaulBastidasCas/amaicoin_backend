package ec.amaicoin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Credenciales de Cloudinary. Sin ellas, solo arranca si se permite simularlo. */
@ConfigurationProperties("amaicoin.cloudinary")
public record CloudinaryProperties(String url, boolean simulate) {

    /** La dirección lleva la clave secreta. */
    @Override
    public String toString() {
        return "CloudinaryProperties[simulate=" + simulate + "]";
    }
}
