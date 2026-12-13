package com.isslab.se_form_backend.ballot;

import com.isslab.se_form_backend.web.account.AccountProblem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.IntStream;

import static com.isslab.se_form_backend.ballot.VotingChoices.Rating.*;
import static org.assertj.core.api.Assertions.*;

class VotingChoicesTest {
    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4})
    void everyPossibleBallotHasExactlyOneAOneCAndTheSamePresenterSet(int count) {
        List<String> ids = IntStream.rangeClosed(1, count).mapToObj(i -> "P" + i).toList();
        for (String best : ids) {
            for (String worst : ids) {
                if (best.equals(worst)) continue;
                var ratings = new VotingChoices(best, worst).ratings(ids);
                assertThat(ratings.keySet()).containsExactlyElementsOf(ids);
                assertThat(ratings.values().stream().filter(A::equals).count()).isEqualTo(1);
                assertThat(ratings.values().stream().filter(C::equals).count()).isEqualTo(1);
                assertThat(ratings.values().stream().filter(B::equals).count()).isEqualTo(count - 2);
            }
        }
    }

    @Test
    void cannotExpandUnknownMissingOrRepeatedChoicesIntoVotes() {
        for (var choices : List.of(new VotingChoices(null, "P2"), new VotingChoices("P1", null),
                new VotingChoices("P1", "P1"), new VotingChoices("P1", "absent"))) {
            assertThatThrownBy(() -> choices.ratings(List.of("P1", "P2")))
                    .isInstanceOfSatisfying(AccountProblem.class, ex -> assertThat(ex.code()).isEqualTo("INVALID_BALLOT"));
        }
    }

    @Test
    void refusesInvalidCommonPresenterSetInsteadOfInventingVotes() {
        for (var ids : List.of(List.<String>of(), List.of("P1"), List.of("P1", "P1"),
                List.of("P1", "P2", "P3", "P4", "P5"))) {
            assertThatThrownBy(() -> new VotingChoices("P1", "P2").ratings(ids)).isInstanceOf(IllegalStateException.class);
        }
    }
}
