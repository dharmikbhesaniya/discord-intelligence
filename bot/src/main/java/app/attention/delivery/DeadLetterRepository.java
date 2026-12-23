package app.attention.delivery;

import org.springframework.data.jpa.repository.JpaRepository;

/** Table {@code dead_letter}. Inserts only, through {@link #save}. */
interface DeadLetterRepository extends JpaRepository<DeadLetterEntity, Long> {
}
