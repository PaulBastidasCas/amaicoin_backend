package ec.amaicoin.avatar.contest.application;

import ec.amaicoin.avatar.wardrobe.infrastructure.AvatarLayer;
import java.util.List;
import java.util.UUID;

/** Un avatar del concurso. {@code votedByMe}: si quien pregunta ya votó por él este mes. */
public record ContestEntry(UUID userId, String publicName, boolean votedByMe, List<AvatarLayer> avatar) {
}
