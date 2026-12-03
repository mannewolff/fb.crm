package org.mwolff.fbcrm.rechnung.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

/** Spring-Data-Zugriff auf {@code angebot_einstellungen}; eine Zeile mit fester Kennung. */
interface SpringDataAngebotseinstellungenRepository
    extends JpaRepository<AngebotseinstellungenEntity, Short> {}
