package org.mwolff.fbcrm.rechnung.infrastructure;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.mwolff.fbcrm.rechnung.domain.Angebotsnummernkreis;
import org.springframework.stereotype.Repository;

/**
 * Setzt den Port {@link Angebotsnummernkreis} mit nativen Anweisungen um, ohne eigene Entity (Plan
 * #578, E5).
 *
 * <p>Die Zaehlweise ist die des Rechnungskreises ({@link JpaNummernkreis}): erst die Jahreszeile
 * mit {@code INSERT … ON CONFLICT DO NOTHING} anlegen, dann mit {@code SELECT … FOR UPDATE} sperren
 * und lesen, dann fortschreiben. Ohne Entity steht das Fortschreiben als eigenes {@code UPDATE} da;
 * es geht sofort an die Datenbank, ein zweiter Zug derselben Transaktion sieht also die neue Zahl.
 *
 * <p>Ohne eigene Transaktionsgrenze, aus demselben Grund wie dort: Die Sperre soll bis zum Ende der
 * Arbeit des Aufrufers halten, und ein Ruecklauf gibt die Nummer wieder frei. Alle Werte gehen als
 * gebundene Parameter hinein (CLAUDE-security.md).
 */
@Repository
class JpaAngebotsnummernkreis implements Angebotsnummernkreis {

  private static final String LESEN =
      "SELECT naechste_nummer FROM angebot_nummernkreis WHERE jahr = :jahr";
  private static final String SETZEN =
      "INSERT INTO angebot_nummernkreis (jahr, naechste_nummer) VALUES (:jahr, :naechste)"
          + " ON CONFLICT (jahr) DO UPDATE SET naechste_nummer = EXCLUDED.naechste_nummer";
  private static final String ANLEGEN =
      "INSERT INTO angebot_nummernkreis (jahr, naechste_nummer) VALUES (:jahr, 1)"
          + " ON CONFLICT (jahr) DO NOTHING";
  private static final String SPERREN = LESEN + " FOR UPDATE";
  private static final String FORTSCHREIBEN =
      "UPDATE angebot_nummernkreis SET naechste_nummer = :naechste WHERE jahr = :jahr";

  private static final String JAHR = "jahr";
  private static final String NAECHSTE = "naechste";

  /** Der Stand eines Zaehlerjahrs, aus dem noch keine Nummer gezogen wurde. */
  private static final int VOR_DER_ERSTEN = 1;

  private final EntityManager entityManager;

  JpaAngebotsnummernkreis(final EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @Override
  public int lies(final int zaehlerjahr) {
    final List<?> stand =
        entityManager.createNativeQuery(LESEN).setParameter(JAHR, zaehlerjahr).getResultList();
    return stand.isEmpty() ? VOR_DER_ERSTEN : ((Number) stand.getFirst()).intValue();
  }

  @Override
  public void setze(final int zaehlerjahr, final int naechsteNummer) {
    entityManager
        .createNativeQuery(SETZEN)
        .setParameter(JAHR, zaehlerjahr)
        .setParameter(NAECHSTE, naechsteNummer)
        .executeUpdate();
  }

  @Override
  public int ziehe(final int zaehlerjahr) {
    // Erst anlegen, dann sperren: Ein FOR UPDATE auf eine fehlende Zeile sperrt nichts.
    entityManager.createNativeQuery(ANLEGEN).setParameter(JAHR, zaehlerjahr).executeUpdate();
    final int gezogen =
        ((Number)
                entityManager
                    .createNativeQuery(SPERREN)
                    .setParameter(JAHR, zaehlerjahr)
                    .getSingleResult())
            .intValue();
    entityManager
        .createNativeQuery(FORTSCHREIBEN)
        .setParameter(JAHR, zaehlerjahr)
        .setParameter(NAECHSTE, gezogen + 1)
        .executeUpdate();
    return gezogen;
  }
}
