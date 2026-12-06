package app.attention.candidates;

import java.util.List;

/**
 * @param selected eligible candidates, strongest first, at most the cap
 * @param overflow eligible candidates beyond the cap; later shown in the inbox only (V-AUTH-06)
 * @param excluded members removed by their own NEVER/IGNORE settings
 * @param denied   members removed because they cannot see the message (or access is unknown)
 */
public record CandidateResult(List<Candidate> selected, List<Candidate> overflow, int excluded, int denied) {
}
