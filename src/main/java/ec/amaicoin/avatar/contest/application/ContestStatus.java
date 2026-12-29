package ec.amaicoin.avatar.contest.application;

import java.util.List;

/** El concurso de este mes en vivo. {@code mine} viene solo si ya recibió algún voto. */
public record ContestStatus(int votesLeft, List<Place> top, VotePosition mine) {

    public record Place(int position, int votes, boolean me, ContestEntry entry) {
    }

    public record VotePosition(int position, int votes) {
    }
}
