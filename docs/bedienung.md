# Bedienung

Dieser Teil der Dokumentation führt durch die Oberfläche von fb.crm. Er beginnt mit dem Einstieg,
sagt, was geschieht, wenn zwei Personen dasselbe zugleich bearbeiten, und folgt dann den beiden
Bereichen, die eine Rechnung voraussetzt: den eigenen Angaben und den Rechnungseinstellungen. Wie
fb.crm eingerichtet, gesichert und aktualisiert wird, steht im Teil „Betrieb". Mit fb.crm arbeiten
mehrere Personen, jede mit einem eigenen Konto und einer von drei Rollen; was die Rolle bedeutet,
steht unter „Mitarbeitende und Rollen".

## Erste Schritte

**Zweck:** Dieser Abschnitt zeigt, wie man sich anmeldet, wie die Oberfläche aufgebaut ist und wo
man diese Dokumentation in fb.crm findet.

**Einstieg:** Im Browser die Adresse der eigenen Instanz öffnen, etwa `https://localhost` oder die
eigene Domain. Wer nicht angemeldet ist, landet auf der Seite „Anmelden".

### Anmelden

Jede Person hat ein eigenes Konto und meldet sich mit ihrer eigenen E-Mail-Adresse
an. Angemeldet wird man mit einem Code, den fb.crm per Mail an diese Adresse schickt. Wer neu ist,
bekommt vorher eine Begrüßungsmail mit der Adresse von fb.crm, sobald ein C-Level das Konto
angelegt hat.

1. Im Feld „E-Mail-Adresse" die eigene Adresse eingeben und „Code anfordern" wählen.
2. Die Seite zeigt nun das Feld „Code" und den Hinweis, dass ein Code unterwegs ist, falls es zu
   dieser Adresse ein Konto gibt. Der Hinweis lautet für jede Adresse gleich; er verrät nicht, ob
   es das Konto gibt.
3. Den sechsstelligen Code aus der Mail in das Feld „Code" eintippen und „Anmelden" wählen.

Danach ist man angemeldet und sieht die Startseite. Ein Code gilt 10 Minuten und nur einmal. Ist
er falsch, abgelaufen oder schon benutzt, meldet die Seite „Der Code ist falsch, abgelaufen oder
schon benutzt. Bitte einen neuen Code anfordern." Über „Andere Adresse" geht es zurück zum ersten
Schritt, dort fordert man einen neuen Code an oder korrigiert die Adresse. Ist der Mailversand
ausgeschaltet, kommt keine Mail: Im Entwicklungsbetrieb steht der Code dann im Protokoll des
Servers, sonst stellt fb.crm keinen Code aus (siehe Teil „Betrieb").

### Aufbau der Oberfläche

Links steht die Schiene mit der Marke oben, rechts der Inhaltsbereich
mit der gewählten Ansicht. Die Schiene trägt zwei Blöcke:

- „Geschäft" mit „Angebote", „Arbeitszeit", „Rechnungen" und „Jahresabschlüsse" — das
  Tagesgeschäft.
- „Stammdaten" mit „Firmen" und „Eigene Angaben" — die Angaben, auf die das Tagesgeschäft
  zurückgreift.

Im Fuß der Schiene stehen „Mitarbeitende", „Administration" und „Dokumentation", darunter die
Karte mit dem Namen des Kontos, seiner Adresse und seiner Rolle. Ein Klick auf diese Karte öffnet ein Menü mit
„Abmelden". Die Taste „Einklappen" neben der Marke verkleinert die Schiene auf ihre Symbole.

Die Schiene sieht je Rolle verschieden aus: Sie zeigt nur, was der eigenen Rolle offensteht. Ein
Employee findet darin weder „Eigene Angaben" noch „Administration"; C-Level und ReadOnly sehen
beide. „Mitarbeitende" sieht nur ein C-Level. Ruft man eine Ansicht, die der eigenen Rolle nicht
offensteht, über ihre Adresse direkt auf, erscheint die Meldung „Diese Ansicht steht deiner Rolle
nicht offen" mit einem Weg zur Startseite. Welche Rolle das eigene Konto hat, steht auf der Karte im Fuß der Schiene.

### Diese Dokumentation in fb.crm

Im Fuß der Schiene „Dokumentation" wählen. Die Dokumentation
ist nur nach der Anmeldung erreichbar; wer nicht angemeldet ist, kommt zuerst auf die Seite
„Anmelden". Zuerst erscheint der Teil „Bedienung"; oben rechts wechselt man zum Teil „Betrieb"
und zurück. Die Karte „Inhalt" führt jeden Abschnitt des gezeigten Teils auf, ein Klick springt zu
ihm. Im Projekt liegt derselbe Text als Datei unter `docs/`.

**Ergebnis:** Man ist angemeldet, sieht die Startseite und findet jeden Bereich über die Schiene.

## Gleichzeitig arbeiten

**Zweck:** Mehrere Personen arbeiten mit fb.crm, und manchmal haben zwei dasselbe Angebot offen.
Speichern beide nacheinander, überschreibt fb.crm die Änderung des Ersten nicht still: Es weist
das zweite Speichern ab, sagt, wer wann geändert hat, und niemand verliert seine Eingaben. Dieser
Abschnitt zeigt, was dann geschieht und wie man weitermacht. Bisher gilt das an diesen Stellen:

- Bei Angeboten gilt es beim Speichern in der Maske „Angebot bearbeiten" und in der Ansicht eines
  Angebots bei „Status weiter", „Status zurück", „Abschließen", „Wieder öffnen", „Stornieren",
  „Storno zurücknehmen" und „Angebotsdokument erzeugen", dazu beim Bearbeiten und Löschen eines
  Kommentars, beim Löschen einer Anlage und beim Ändern und Erledigen der Wiedervorlage.
- An einer Rechnung gilt es beim Speichern und Löschen des Entwurfs, bei „Rechnung stellen", bei
  „Als bezahlt markieren", „Abschreiben" und „Zurück auf gestellt" und bei „Zahlungserinnerung
  erzeugen".
- An einer nachgetragenen Rechnung gilt es in jedem Zustand beim Speichern in der Maske
  „Nachgetragene Rechnung bearbeiten", beim Ersetzen oder Entfernen ihres PDFs, beim Löschen und bei
  „Als bezahlt markieren", „Abschreiben" und „Zurück auf gestellt".
- Unter „Administration" gilt es beim Speichern der Einstellungen zur Rechnung.
- Bei den Eigenen Angaben gilt es beim Speichern der Angaben und in der Karte „Briefpapier" beim
  Hochladen, Ersetzen und Entfernen des Briefpapiers und bei „Einstellungen speichern".
- Bei Firmen und Ansprechpartnern gilt es beim Speichern in den Masken „Firma bearbeiten" und
  „Ansprechpartner bearbeiten", bei „Stilllegen" und „Wieder aktivieren", beim Bearbeiten und
  Löschen eines Eintrags im Verlauf und beim Ändern und Erledigen der Wiedervorlage.
- In der Arbeitszeit gilt es beim Speichern im Dialog „Arbeitszeit ändern" und beim Löschen eines
  Eintrags.
- Unter „Mitarbeitende" gilt es beim Speichern in der Maske „Konto bearbeiten" und bei „Stilllegen"
  und „Wieder aktivieren".

Das Angebot zählt dabei als Ganzes, mit seinen Positionen und seinem Status; jeder Kommentar und
jeder Eintrag im Verlauf ist ein Eintrag für sich, und auch die Wiedervorlage ist ein Eintrag für
sich.

**Einstieg:** Die Abweisung erscheint von selbst, wenn man „Speichern" wählt und jemand anderes
das Angebot seit dem Öffnen gespeichert hat. Solange der geöffnete Stand aktuell ist, merkt man vom
Schutz nichts.

1. Oben in der Maske steht „Nicht ausgeführt" mit einem Satz wie „Anna hat diesen Eintrag
   inzwischen geändert (10:42)." Am selben Tag nennt er die Uhrzeit, sonst Datum und Uhrzeit. War
   es die eigene Änderung aus einem anderen Fenster, lautet er „Du hast diesen Eintrag inzwischen in
   einem anderen Fenster geändert". Die eigenen Eingaben stehen weiter im Formular.
2. „Neu laden" wählen. Das Formular zeigt nun den aktuellen Stand, so wie der andere ihn
   gespeichert hat. Daneben stehen unter „Deine Eingaben" die eigenen Werte Feld für Feld zum
   Kopieren.
3. Die eigene Änderung auf dem neuen Stand erneut eintragen, etwa den Titel aus „Deine Eingaben"
   in das Feld „Titel" kopieren.
4. „Speichern" wählen. Gespeichert wird jetzt auf dem aktuellen Stand, und die Änderung des anderen
   bleibt erhalten.
5. „Verwerfen" unter „Deine Eingaben" nimmt die eigenen Werte weg, sobald man sie nicht mehr
   braucht.

### Angebot

In der Ansicht eines Angebots steht dieselbe Meldung über der Karte, wenn ein Statuswechsel, ein
Storno oder die Rücknahme eines Stornos abgewiesen wird. Die Ansicht zeigt dann weiter den Stand,
den man gesehen hat. „Neu laden" holt den aktuellen Stand samt Status; danach wählt man die Taste
erneut, wenn der Wechsel auf dem neuen Stand noch passt. Einen Grund für das Storno trägt man dabei
im Dialog neu ein.

Auch „Angebotsdokument erzeugen" prüft den Stand: Hat ein anderer das Angebot seit dem Öffnen
geändert, oder man selbst in einem anderen Fenster, entsteht kein Dokument, und fb.crm vergibt keine
Angebotsnummer. Nach „Neu laden" erzeugt man das Dokument aus dem aktuellen Stand. Umgekehrt weist
das Erzeugen das Speichern eines anderen nicht ab, der das Angebot gerade in der Maske offen hat:
Die Angebotsnummer zählt nicht zu dem Stand, den fb.crm dabei prüft.

In der Karte „Wiedervorlage" steht die Meldung oben in der Karte, wenn ein anderer die
Wiedervorlage seit dem Öffnen geändert oder erledigt hat, oder man selbst in einem anderen Fenster.
Sie nennt, wer es wann war; bei einer erledigten Wiedervorlage lautet sie etwa „Anna hat diesen
Eintrag inzwischen erledigt (10:42)." Datum und Notiz bleiben im Formular, und darunter stehen
sie unter „Deine Eingaben" zum Kopieren. „Neu laden" zeigt den aktuellen Stand: die geänderte
Wiedervorlage im Formular, oder „Nichts vorgemerkt.", wenn sie erledigt ist. War beim Setzen
inzwischen schon eine Wiedervorlage gesetzt, wird das Setzen ebenso abgewiesen, statt die andere zu
ersetzen; nach „Neu laden" ändert man die vorhandene. Die Wiedervorlage und das Angebot sind
getrennte Einträge: Wer die Wiedervorlage setzt, ändert oder erledigt, weist das Speichern des
Angebots nicht ab, und umgekehrt.

### Kommentare

In der Karte „Kommentare" steht die Meldung über dem Feld „Neuer Kommentar", wenn ein anderer den
Kommentar inzwischen bearbeitet hat. Der eigene Text bleibt im Feld. „Neu laden" setzt den
aktuellen Text ins Feld und zeigt den eigenen unter „Deine Eingaben". Hat ein anderer den Kommentar
inzwischen gelöscht, nennt die Meldung, wer ihn wann gelöscht hat. Statt „Neu laden" führt dann
„Zur Übersicht" zur Liste der Angebote, und der eigene Text bleibt im Feld zum Kopieren. Einen neuen
Kommentar schreibt man immer ohne Rückfrage, auch wenn ein anderer das Angebot gerade bearbeitet;
dessen Speichern wird dadurch nicht abgewiesen.

### Anlagen

In der Karte „Anlagen" steht die Meldung über der Liste, wenn man eine Anlage löschen will, die
inzwischen gelöscht ist — von einem anderen oder von einem selbst in einem anderen Fenster. Sie
nennt, wer die Anlage wann gelöscht hat, und „Zur Übersicht" führt zur Liste der Angebote. Eine
Anlage ändert sich nie; darum gibt es bei ihr nichts neu zu laden. Eine neue Anlage lädt man immer
ohne Rückfrage hoch. Die Ausnahme ist „Angebotsdokument erzeugen": Das Dokument entsteht aus dem
Angebot, darum prüft fb.crm dabei den Stand des Angebots; die Meldung steht dann über der Karte mit
dem Titel und nicht in der Karte „Anlagen".

### Rechnung

An einer Rechnung steht die Meldung oben über der Kopfkarte. Wird das Speichern des Entwurfs
abgewiesen, bleiben die eigenen Mengen und Texte in der Maske; „Neu laden" zeigt den aktuellen
Entwurf und die eigenen Werte unter „Deine Eingaben", wie in der Maske eines Angebots. Bei „Rechnung
stellen" zählt allein der Entwurf: Hat ihn ein anderer seit dem Öffnen geändert, wird nichts
gestellt und keine Nummer verbraucht. Man lädt neu, sieht sich den Entwurf an und stellt ihn
erneut. Hat dagegen jemand inzwischen das Angebot, die Einstellungen zur Rechnung, die Eigenen
Angaben oder den Briefbogen geändert, wird trotzdem gestellt — mit dem Stand von diesem Augenblick.
Dasselbe gilt für „Abschreiben" und „Zurück auf gestellt": Nach einer Abweisung holt „Neu laden"
den aktuellen Zustand der Rechnung, danach wählt man die Taste erneut, wenn sie noch passt. Bei „Als
bezahlt markieren" steht die Meldung nach einer Abweisung im Dialog zum Zahlungsdatum, nicht über
der Kopfkarte, und das eingegebene Zahlungsdatum bleibt stehen, wie beim Stornieren. Es entsteht
kein Zahlungsdatum; „Neu laden" im Dialog holt den aktuellen Zustand und schließt ihn, danach wählt
man die Taste erneut, wenn sie noch passt.
Auch „Stornieren" wird abgewiesen, wenn sich die Rechnung seit dem Öffnen geändert hat, etwa weil
sie inzwischen bezahlt ist: Es entsteht keine Stornorechnung, keine Nummer ist verbraucht, die
Meldung steht in der Rückfrage, und der eingegebene Grund bleibt stehen. Eine Änderung am Angebot
weist das Stornieren nicht ab.
Ebenso wird „Zahlungserinnerung erzeugen" wie jeder andere Schritt abgewiesen, wenn sich die Rechnung
seit dem Öffnen geändert hat, etwa weil eine Kollegin sie inzwischen als bezahlt markiert hat: Es
entsteht keine Zahlungserinnerung, und die Meldung über der Kopfkarte nennt, wer die Rechnung wann
geändert hat. „Neu laden" zeigt den aktuellen Stand; ist die Rechnung noch überfällig, wählt man die
Taste erneut. Wer dagegen inzwischen nur eine andere Zahlungserinnerung erzeugt hat, weist das
eigene Erzeugen nicht ab: Dann entstehen zwei.

„Entwurf löschen" löscht nur den Entwurf, den man gesehen hat: Hat ihn ein anderer seit dem Öffnen
geändert, bleibt er stehen, und die Meldung nennt die Änderung. Ist der Entwurf inzwischen gelöscht
— von einem anderen oder von einem selbst in einem anderen Fenster —, wird jede Taste daran
abgewiesen: Speichern, Löschen, „Rechnung stellen" und der Ausgang der Forderung. Die Meldung nennt,
wer ihn wann gelöscht hat, „Zur Übersicht" führt zur Liste der Rechnungen, und die eigenen Werte
stehen weiter in der Maske und unter „Deine Eingaben" zum Kopieren. Ein gelöschter Entwurf zählt
nirgends mehr mit: Seine Mengen sind am Angebot wieder offen.

### Nachgetragene Rechnung

In der Maske „Nachgetragene Rechnung bearbeiten" steht die Meldung oben im Formular, wenn ein
anderer die Rechnung seit dem Öffnen geändert hat — ihre Angaben, ihren Zustand oder ihr PDF.
Kunde, Nummer, Datum und Beträge bleiben in der Maske stehen. „Neu laden" zeigt den aktuellen Stand
und die eigenen Werte unter „Deine Eingaben"; ein gewähltes PDF steht dann nur noch dort und wird
nicht mitgespeichert, bis man es erneut wählt. In der Ansicht der nachgetragenen Rechnung steht die
Meldung über der Kopfkarte, wenn „Abschreiben" oder „Zurück auf gestellt" abgewiesen wird; „Neu
laden" holt den aktuellen Zustand, danach wählt man die Taste erneut, wenn sie noch passt. Bei „Als
bezahlt markieren" steht die Meldung nach einer Abweisung im Dialog zum Zahlungsdatum, nicht über
der Kopfkarte, und das eingegebene Zahlungsdatum bleibt stehen, wie beim Stornieren; „Neu laden" im
Dialog holt den aktuellen Zustand und schließt ihn.

„Löschen" an einer nachgetragenen Rechnung löscht nur die Rechnung, die man gesehen hat: Hat sie ein
anderer seit dem Öffnen geändert, bleibt sie samt ihrem PDF stehen, und die Meldung nennt die
Änderung. Ist die nachgetragene Rechnung inzwischen gelöscht, wird jede Taste daran abgewiesen —
Speichern, Löschen, das PDF und der Ausgang der Forderung. Die Meldung nennt, wer sie wann gelöscht
hat, „Zur Übersicht" führt zur Liste der Rechnungen, und in der Maske stehen die eigenen Werte weiter
im Formular und unter „Deine Eingaben" zum Kopieren. Eine gelöschte nachgetragene Rechnung zählt
nirgends mehr mit, weder in der Übersicht noch auf der Startseite oder im Jahresabschluss, und ihre
Nummer ist wieder frei.

### Administration

Unter „Administration" steht die Meldung oben in der Karte „Rechnung", wenn ein anderer die
Einstellungen zur Rechnung seit dem Öffnen gespeichert hat. Muster, nächste Nummer, Steuersatz,
Zahlungsziel und der Schalter „Kleinunternehmer nach § 19 UStG" bleiben, wie man sie eingestellt
hat; „Neu laden" zeigt den aktuellen Stand und die eigenen Werte unter „Deine Eingaben", den Schalter
dort als „Kleinunternehmer nach § 19 UStG: ein" oder „aus". Für die Einstellungen zum Angebot
steht dieselbe Meldung oben in der Karte „Angebot", mit „Neu laden" und „Deine Eingaben" dort.
Die beiden Karten werden getrennt gespeichert und getrennt geschützt: Wer die Karte „Angebot"
speichert, berührt die Karte „Rechnung" nicht, und umgekehrt.

### Eigene Angaben

Bei den Eigenen Angaben steht die Meldung oben in der Karte „Eigene Angaben", wenn ein anderer
die Angaben seit dem Öffnen gespeichert hat. Die eigenen Werte bleiben in den Feldern; „Neu laden"
zeigt den aktuellen Stand und die eigenen Werte unter „Deine Eingaben". Beim Stellen einer
Rechnung gelten die Eigenen Angaben, wie sie in diesem Augenblick sind; eine Änderung daran weist
das Stellen nicht ab.

### Briefpapier

In der Karte „Briefpapier" steht die Meldung über dem Briefpapier. Der Briefbogen zählt als ein
Eintrag: Hat ein anderer inzwischen ein Briefpapier hochgeladen, ersetzt oder entfernt, wird auch
„Einstellungen speichern" für Schalter und Ränder abgewiesen, und umgekehrt. Schalter und Ränder
bleiben in den Feldern; „Neu laden" zeigt den aktuellen Briefbogen und die eigenen Werte unter
„Deine Eingaben", nach einem abgewiesenen Hochladen auch den Namen der gewählten Datei. Das eigene
Hochladen weist das eigene Speichern danach nicht ab.

### Firmen und Ansprechpartner

In den Masken „Firma bearbeiten" und „Ansprechpartner bearbeiten" steht die Meldung oben im
Formular, wenn ein anderer die Firma beziehungsweise den Ansprechpartner seit dem Öffnen geändert
hat — seine Angaben oder seinen Stand als aktiv oder stillgelegt. Die eigenen Angaben bleiben in den
Feldern; „Neu laden" zeigt den aktuellen Stand und die eigenen Werte unter „Deine Eingaben". In der
Ansicht einer Firma steht die Meldung oben auf der Seite, wenn „Stilllegen" oder „Wieder
aktivieren" an der Firma oder an einem Ansprechpartner abgewiesen wird; „Neu laden" holt den
aktuellen Stand, danach wählt man den Eintrag erneut, wenn er noch passt. Firma und
Ansprechpartner sind getrennte Einträge: Wer die Firma ändert, weist das Speichern eines
Ansprechpartners nicht ab. Eine neue Firma und einen neuen Ansprechpartner legt man immer ohne
Rückfrage an.

Jeder Eintrag im Verlauf einer Firma ist ein eigener Eintrag. In der Karte „Verlauf" steht die
Meldung über dem Feld „Neuer Eintrag", wenn ein anderer den Eintrag inzwischen geändert oder
gelöscht hat, oder man selbst in einem anderen Fenster; sie nennt, wer es wann war. Der eigene Text
bleibt zum Kopieren stehen. Nach einer Änderung setzt „Neu laden" den aktuellen Text ins Feld und
zeigt den eigenen unter „Deine Eingaben". Ist der Eintrag gelöscht, bleibt man auf der Seite der
Firma: Der Verlauf zeigt den aktuellen Stand, und der eigene Text steht unter „Deine Eingaben". Der
Verlauf und die Firma sind getrennte Einträge: Ein Eintrag im Verlauf weist das Speichern der Firma
oder eines Ansprechpartners nicht ab, und umgekehrt. Einen neuen Eintrag schreibt man immer ohne
Rückfrage.

Die Wiedervorlage einer Firma ist ebenfalls ein eigener Eintrag. In der Karte „Wiedervorlage" steht
die Meldung oben in der Karte, wenn ein anderer die Wiedervorlage seit dem Öffnen geändert oder
erledigt hat, oder man selbst in einem anderen Fenster; sie nennt, wer es wann war, bei einer
erledigten Wiedervorlage mit „erledigt". Datum und Notiz bleiben im Formular und stehen unter
„Deine Eingaben" zum Kopieren. „Neu laden" zeigt den aktuellen Stand, nach dem Erledigen „Nichts
vorgemerkt.". Ein Setzen, während inzwischen schon eine gesetzt ist, wird ebenso abgewiesen. Die
Wiedervorlage weist das Speichern der Firma oder eines Ansprechpartners nicht ab, und umgekehrt.

### Arbeitszeit

Im Dialog „Arbeitszeit ändern" steht die Meldung oben im Dialog, wenn ein anderer den Eintrag seit
dem Laden der Monatsliste geändert hat — auch dann, wenn ein C-Level den Eintrag einer anderen
Person korrigiert. Tag, Uhrzeiten, Person und Position bleiben in den Feldern. „Neu laden" zeigt den
aktuellen Stand des Eintrags und die eigenen Werte unter „Deine Eingaben"; die Monatsliste dahinter
lädt dabei mit. Hat der andere den Eintrag inzwischen in einen anderen Monat oder an eine andere
Person gegeben, sagt der Dialog das; dann schließt man ihn und öffnet den Eintrag in der Liste neu,
die eigenen Werte stehen bis dahin unter „Deine Eingaben" zum Kopieren. Eine neue Arbeitszeit erfasst
man mit „Zeit erfassen" immer ohne Rückfrage.

„Löschen" im Menü ⋯ einer Zeile der Arbeitszeit löscht nur den Eintrag, den man in der Liste gesehen
hat: Hat ihn ein anderer seither geändert, bleibt er stehen, und die Meldung über der Liste nennt
die Änderung; „Neu laden" holt den Monat. Ist der Eintrag inzwischen gelöscht — von einem anderen
oder von einem selbst in einem anderen Fenster —, wird jede Aktion daran abgewiesen, Speichern wie
Löschen, und es entsteht nichts neu. Die Meldung nennt, wer ihn wann gelöscht hat, und „Zur
Übersicht" führt zurück zur Liste der Arbeitszeit, die dann frisch geladen ist; im Dialog
„Arbeitszeit ändern" schließt sich der Dialog dabei. Ein gelöschter Eintrag zählt nirgends mehr
mit — weder in der Monatsliste noch in den Stunden am Angebot, im Vorschlag einer Rechnung, auf der
Startseite oder im Jahresabschluss —, und seine Zeit ist für einen neuen Eintrag wieder frei.

### Mitarbeitende

In der Maske „Konto bearbeiten" steht die Meldung oben im Formular, wenn ein anderer C-Level das
Konto seit dem Öffnen geändert, stillgelegt oder wieder aktiviert hat. Adresse, Name und Rolle
bleiben in den Feldern; „Neu laden" zeigt den aktuellen Stand und die eigenen Werte unter „Deine
Eingaben". In der Ansicht „Mitarbeitende" steht die Meldung über der Liste, wenn „Stilllegen" oder
„Wieder aktivieren" abgewiesen wird; „Neu laden" holt die Liste, danach wählt man den Eintrag
erneut, wenn er noch passt. Dass sich die Person selbst an- oder abmeldet, weist nichts ab: Das
Konto gilt dadurch nicht als geändert. Ein neues Konto legt man immer ohne Rückfrage an.

**Ergebnis:** Angebot und Rechnung tragen die Änderungen beider, und keine ist unbemerkt verloren
gegangen.

## Eigene Angaben

**Zweck:** Die eigenen Angaben sind der Absender von fb.crm: Name, Anschrift, Kontakt, Steuer- und
Bankangaben. Sie erscheinen auf jeder Rechnung. Ohne sie lässt sich keine Rechnung stellen —
fb.crm verlangt dafür den Namen, Straße und Hausnummer, Postleitzahl, Ort, IBAN und Kontoinhaber
und die Steuernummer oder die Umsatzsteuer-Identifikationsnummer. Die bisherige Bankverbindung als
Text genügt dafür nicht mehr; die BIC darf fehlen.

**Einstieg:** In der Schiene im Block „Stammdaten" den Eintrag „Eigene Angaben" wählen. Die
Ansicht zeigt oben das Formular „Eigene Angaben" und darunter die Karte „Briefpapier". Speichern,
Briefpapier hochladen, ersetzen und entfernen kann nur ein C-Level; ReadOnly liest die Angaben nur
und kann den Probedruck holen.

### Angaben speichern

1. Die Felder ausfüllen: „Name", „Berufsbezeichnung", „Straße und Hausnummer", „Postleitzahl",
   „Ort", „Land", „E-Mail-Adresse", „Telefon", „Webadresse", „Steuernummer",
   „Umsatzsteuer-Identifikationsnummer", „Kontoinhaber", „IBAN" und „BIC (optional)".
2. „Speichern" wählen.

Kein Feld ist Pflicht beim Speichern: Die Angaben lassen sich nach und nach vervollständigen.
Nach dem Speichern steht „Die Angaben sind gespeichert." über dem Formular. Ist ein Wert zu lang,
steht die Meldung am betroffenen Feld. „Abbrechen" nimmt alle ungespeicherten Änderungen zurück
auf den zuletzt gespeicherten Stand.

### Bankverbindung

Die Bankverbindung steht in drei Feldern: „Kontoinhaber", „IBAN" und „BIC".
Die BIC darf leer bleiben. Die IBAN darf mit oder ohne Leerzeichen eingetragen werden; fb.crm
prüft sie beim Speichern. Ist sie ungültig, etwa weil die Prüfziffer nicht stimmt, steht die
Meldung am Feld „IBAN", und nichts wird gespeichert. Ebenso wird eine BIC in falscher Form
abgewiesen.

Früher war die Bankverbindung ein einziges Textfeld. Bei der Umstellung hat fb.crm daraus eine
gültige IBAN und BIC übernommen, wo es eine fand, und als Kontoinhaber den eigenen Namen
eingetragen. Solange IBAN oder Kontoinhaber nicht gespeichert sind, steht unter den Feldern der
Hinweis „Bisherige Bankverbindung: … Bitte in die Felder oben übernehmen." mit dem früheren Text.
Die Angaben daraus in die Felder übertragen und speichern; danach verschwindet der Hinweis.
Rechnungen, die vor der Umstellung gestellt wurden, behalten ihre damalige Bankzeile.

### Briefpapier

Die Karte „Briefpapier" legt fest, worauf eine Rechnung gedruckt wird. Ohne
Briefpapier steht dort „Noch kein Briefpapier hinterlegt. Rechnungen tragen die Gestaltung von
fb.crm."

1. „Briefpapier hochladen" wählen und ein PDF auswählen. Es darf höchstens 5 MB groß sein, höchstens
   zwei Seiten haben und muss A4 hochkant sein. Danach zeigt die Karte Dateiname, Größe und
   Seitenzahl des Briefpapiers.
2. Mit den beiden Schaltern festlegen, was fb.crm auf das Briefpapier eindruckt: „Absenderzeile
   eindrucken" setzt die kleine Absenderzeile über die Anschrift des Empfängers, „Steuer- und
   Bankzeile eindrucken" setzt die Zeile mit Steuer- und Bankangaben unten auf jede Seite. Trägt
   das Briefpapier diese Angaben schon selbst, bleibt der jeweilige Schalter aus.
3. Die sechs Ränder in Millimetern eintragen, mit höchstens einer Nachkommastelle, Komma oder
   Punkt: „Linker Rand (mm)", „Rechter Rand (mm)", „Beginn des Inhalts auf Seite 1 (mm)",
   „Unterer Rand auf Seite 1 (mm)", „Oberer Rand auf Folgeseiten (mm)" und „Unterer Rand auf
   Folgeseiten (mm)". Die Ränder halten den Text von den gedruckten Teilen des Briefpapiers fern.
4. „Einstellungen speichern" wählen. Danach steht „Die Einstellungen sind gespeichert." in der
   Karte.
5. „Probedruck" wählen. fb.crm gibt die Datei `Probedruck.pdf` heraus: eine Rechnung mit
   Beispieldaten und den eigenen Angaben auf dem hinterlegten Briefpapier, quer über jede Seite
   mit „Muster" gekennzeichnet. Daran lässt sich prüfen, ob Schalter und Ränder passen.

Mit „Briefpapier ersetzen" lässt sich ein anderes PDF hinterlegen, mit „Briefpapier entfernen"
druckt fb.crm wieder in seiner eigenen Gestaltung. Schalter und Ränder bleiben dabei, wie sie
eingestellt waren.

**Ergebnis:** Die eigenen Angaben sind gespeichert, und der Probedruck zeigt, wie eine Rechnung
auf dem eigenen Briefpapier aussieht.

## Rechnungseinstellungen

**Zweck:** Die Rechnungseinstellungen legen fest, woraus Nummer, Steuer und Zahlungsziel einer
Rechnung entstehen: das Muster der Rechnungsnummer, die nächste laufende Nummer, den
Mehrwertsteuersatz und das Zahlungsziel in Tagen. Daneben legen sie fest, woraus die Nummer eines
Angebotsdokuments entsteht: das Muster der Angebotsnummer und die nächste laufende Nummer der
Angebote.

**Einstieg:** Im Fuß der Schiene „Administration" wählen. Die Seite zeigt zwei Bereiche, jeden in
einer eigenen Karte: „Rechnung" und darunter „Angebot". Jede Karte wird für sich gespeichert.
Speichern kann hier nur ein C-Level; ReadOnly liest die Einstellungen nur.

### Einstellungen setzen

1. Im Feld „Muster der Rechnungsnummer" das Muster eintragen. `{NNNN}` steht für die laufende
   Nummer, die Zahl der N ist ihre Mindestbreite; `{JJJJ}` steht für das vierstellige und `{JJ}`
   für das zweistellige Jahr. Das Muster braucht genau einen Platzhalter für die laufende Nummer,
   höchstens einen für das Jahr und sonst nur Buchstaben, Ziffern und die Zeichen `-`, `_`, `/`
   und `.`. Beispiel: `{NNNN}-{JJJJ}` ergibt `0003-2026`.
2. Im Feld „Nächste laufende Nummer" die Nummer eintragen, mit der die nächste Rechnung gestellt
   wird — eine ganze Zahl ab 1.
3. Unter dem Muster steht laufend „Nächste Rechnungsnummer:" mit der Nummer, die sich aus Muster
   und nächster Nummer im laufenden Jahr ergibt.
4. Im Feld „Mehrwertsteuersatz in Prozent" den Steuersatz eintragen, etwa `19` oder `19,5` — eine
   Zahl von 0 bis 100 mit höchstens zwei Nachkommastellen. Direkt darunter steht der Schalter
   „Kleinunternehmer nach § 19 UStG" (siehe „Kleinunternehmer").
5. Im Feld „Zahlungsziel in Tagen" die Zahl der Tage eintragen, die der Kunde bis zur Zahlung hat
   — eine ganze Zahl ab 0.
6. „Speichern" wählen.

Nach dem Speichern steht „Die Einstellungen sind gespeichert." über dem Formular. Was nicht
stimmt, meldet die Seite am betroffenen Feld, und es wird nichts gespeichert. „Abbrechen" nimmt
alle ungespeicherten Änderungen zurück auf den zuletzt gespeicherten Stand.

### Kleinunternehmer

Wer Kleinunternehmer nach § 19 UStG ist, berechnet auf keiner Rechnung Mehrwertsteuer. Dafür steht
in der Karte „Rechnung" direkt unter dem Feld „Mehrwertsteuersatz in Prozent" der Schalter
„Kleinunternehmer nach § 19 UStG". Er ist ausgeschaltet, bis ihn jemand einschaltet; wirksam wird er
mit „Speichern".

- Ist der Schalter eingeschaltet, ist das Feld „Mehrwertsteuersatz in Prozent" gesperrt und zeigt
  den zuletzt gespeicherten Satz mit dem Hinweis „Ruht, solange der Schalter eingeschaltet ist.".
  Der Satz bleibt gespeichert, wirkt aber auf keine Rechnung. Wer den Satz vorher geändert und
  noch nicht gespeichert hat, sieht ihn beim Einschalten wieder auf dem gespeicherten Wert; eine
  Meldung an diesem Feld verschwindet.
- Nach dem Ausschalten gilt der gespeicherte Satz wieder, ohne dass man ihn neu eintragen muss.
- Der Schalter gilt für jede Rechnung, die nach dem Speichern gestellt wird: Sie entsteht ohne
  Mehrwertsteuer und trägt den Hinweis nach § 19 UStG. Entwürfe, die schon bestehen, rechnen sofort
  nach dem neuen Stand. Ein Datum, ab dem der Wechsel gilt, gibt es nicht.
- Kleinunternehmer ist eine Betriebsart und kein Grund, eine Rechnung ohne Mehrwertsteuer zu
  stellen: In der Auswahl „Mehrwertsteuer" am Entwurf steht er nicht.
- Speichern kann den Schalter nur ein C-Level. Wer die Einstellungen nur lesen darf, sieht, ob er
  eingeschaltet ist, kann ihn aber nicht bedienen.

### Gestellte Rechnungen bleiben, wie sie sind

Eine gestellte Rechnung hält ihre Nummer, ihren
Steuersatz und ihr Zahlungsziel fest. Eine spätere Änderung der Rechnungseinstellungen berührt sie
nicht mehr; sie gilt erst für die nächste Rechnung, die gestellt wird.

### Bereich „Angebot"

In der Karte „Angebot" steht der Nummernkreis der Angebote. Eine Angebotsnummer bekommt ein Angebot
beim ersten Erzeugen seines Angebotsdokuments.

1. Im Feld „Muster der Angebotsnummer" das Muster eintragen. Es gelten dieselben Regeln wie für
   das Muster der Rechnungsnummer: genau ein Platzhalter für die laufende Nummer wie `{NNNN}`,
   höchstens einer für das Jahr (`{JJJJ}` oder `{JJ}`) und sonst nur Buchstaben, Ziffern und die
   Zeichen `-`, `_`, `/` und `.`. Das Jahr ist das Jahr des Tages, an dem die Nummer vergeben wird.
2. Im Feld „Nächste laufende Nummer" die Nummer eintragen, mit der das nächste Angebot seine
   Nummer bekommt — eine ganze Zahl ab 1. Ist die Nummer, die sich daraus ergäbe, schon an ein
   Angebot vergeben, meldet die Karte das an diesem Feld und speichert nichts.
3. Unter dem Muster steht laufend „Nächste Angebotsnummer:" mit der Nummer, die sich aus Muster und
   nächster Nummer im laufenden Jahr ergibt.
4. „Speichern" in der Karte „Angebot" wählen.

Solange niemand etwas eingestellt hat, gilt das Muster `AN-{JJJJ}-{NNNN}` mit der nächsten
laufenden Nummer 1; das erste Angebotsdokument trägt dann etwa `AN-2026-0001`. Der Nummernkreis der
Angebote ist von dem der Rechnungen getrennt: Eine Angebotsnummer verbraucht keine Rechnungsnummer
und umgekehrt, und das Speichern der einen Karte berührt die andere nicht. Eine Änderung an Muster
oder nächster Nummer gilt erst für die nächste vergebene Angebotsnummer; schon vergebene Nummern
bleiben, wie sie sind.

**Ergebnis:** Die Einstellungen sind gespeichert, und die Vorschauen zeigen die Nummern, die die
nächste gestellte Rechnung und das nächste Angebot mit seinem ersten Angebotsdokument tragen.

## Firmen und Ansprechpartner

**Zweck:** Eine Firma ist der Kunde, an den Angebote und Rechnungen gehen. Sie trägt Name,
Anschrift und Steuerangaben, dazu ihre Ansprechpartner. Auf der Seite einer Firma laufen ihre
Angebote zusammen.

**Einstieg:** In der Schiene im Block „Stammdaten" den Eintrag „Firmen" wählen. Die Übersicht
zeigt die Firmen mit „Firma", „Ort" und „Ansprechpartner". Das Feld „Firmen durchsuchen …"
schränkt die Liste ein, der Schalter „auch stillgelegte" zeigt auch stillgelegte Firmen an. Ein
Klick auf den Namen öffnet die Seite der Firma.

### Firma anlegen

1. In der Übersicht „Neue Firma" wählen.
2. Die Felder ausfüllen: „Name" und „Land" sind Pflicht, dazu „Straße und Hausnummer",
   „Postleitzahl", „Ort", „Steuernummer" und „Umsatzsteuer-Identifikationsnummer". „Land" ist
   eine Auswahl aus der Länderliste und beim Anlegen mit Deutschland vorbelegt. Ein anderes Land
   lässt sich aus der Liste wählen oder durch Tippen seines Namens suchen, etwa „Österreich".
3. „Anlegen" wählen. fb.crm öffnet die Seite der neuen Firma. Ihre Adresszeile nennt das Land mit
   seinem Namen.

Eine Rechnung an die Firma lässt sich erst stellen, wenn Name, Straße und Hausnummer, Postleitzahl
und Ort eingetragen sind. „Bearbeiten" auf der Seite der Firma öffnet dieselben Felder, „Speichern"
übernimmt die Änderung.

### Ansprechpartner anlegen und bearbeiten

1. Auf der Seite der Firma „Neuer Ansprechpartner" wählen.
2. Die Felder ausfüllen: „Vorname", „Nachname", „Rolle", „E-Mail-Adresse", „Telefon Festnetz" und
   „Telefon Mobil".
3. „Anlegen" wählen. Der Ansprechpartner steht danach in der Karte „Ansprechpartner" der Firma.

Ändern lässt sich ein Ansprechpartner über das Menü ⋯ an seinem Eintrag mit „Bearbeiten"; dort
steht auch „Stilllegen". Ein stillgelegter Ansprechpartner steht bei neuen Angeboten nicht mehr
zur Wahl, seine Angaben bleiben erhalten, und „Wieder aktivieren" holt ihn zurück.

### Firma stilllegen

Auf der Seite der Firma das Menü ⋯ öffnen und „Stilllegen" wählen. fb.crm
fragt vorher nach: Eine stillgelegte Firma steht nicht mehr zur Auswahl, ihre Angebote bleiben
erhalten. Die Firma trägt danach den Zustand „Stillgelegt" und erscheint in der Übersicht nur noch
mit dem Schalter „auch stillgelegte". An einer stillgelegten Firma entsteht kein neues Angebot.
„Wieder aktivieren" im selben Menü macht den Schritt rückgängig.

### Verlauf

Im Verlauf hält man fest, was mit der Firma besprochen wurde, etwa ein Telefonat, ein Treffen oder
eine Absprache per Mail. Die Karte „Verlauf" steht als letzte Karte auf der Seite der Firma; ohne
Einträge sagt sie „Noch nichts festgehalten."

1. In der Karte „Verlauf" den Text in das Feld „Neuer Eintrag" schreiben. Ein Eintrag hat
   höchstens 2.000 Zeichen; Zeilenumbrüche bleiben erhalten.
2. Unter „Ansprechpartner" wahlweise einen der aktiven Ansprechpartner der Firma wählen, um den es
   ging, oder „kein Ansprechpartner" stehen lassen.
3. „Eintrag speichern" wählen. Der Eintrag steht danach oben in der Liste.

Jeder Eintrag nennt seinen Verfasser und Datum und Uhrzeit, zu der er gespeichert wurde, dazu den
gewählten Ansprechpartner. Den Zeitpunkt setzt fb.crm, er lässt sich nicht ändern; wer etwas
nachträgt, schreibt den Tag in den Text. Der neueste Eintrag steht oben. Über das Menü ⋯ am Eintrag
lässt er sich mit „Bearbeiten" im Text und im Ansprechpartner ändern; Verfasser und Zeitpunkt
bleiben dabei, wie sie waren. „Löschen" im selben Menü entfernt ihn nach einer Rückfrage.

An einer stillgelegten Firma lässt sich der Verlauf weiter lesen und schreiben. Ein stillgelegter
Ansprechpartner steht für neue Einträge nicht mehr zur Wahl, seine Einträge nennen ihn weiter. Beim
Bearbeiten eines solchen Eintrags bleibt er vorbelegt und trägt den Zusatz „(stillgelegt)"; man kann
speichern, ohne ihn zu ändern. Wählt man einen anderen oder keinen, steht er danach nicht mehr zur
Wahl.

### Wiedervorlage

Mit der Wiedervorlage merkt man sich, wann man eine Firma wieder aufgreift, etwa „im Januar wegen
Folgeauftrag anrufen". Sie besteht aus einem Datum und einer kurzen Notiz und gehört allen
gemeinsam. Die Karte „Wiedervorlage" ist die erste Karte auf der Seite der Firma, über Name,
Anschrift und Zustand; ohne Wiedervorlage sagt sie „Nichts vorgemerkt."

1. In der Karte „Wiedervorlage" „Wiedervorlage setzen" wählen.
2. Unter „Datum" den Tag eintragen. Das Datum ist Pflicht und hat keine Uhrzeit; es darf heute, in
   der Zukunft oder in der Vergangenheit liegen. Ohne Datum sagt die Karte „Bitte ein Datum
   angeben."
3. Unter „Notiz" wahlweise einen kurzen Text eintragen. Die Notiz ist einzeilig und hat höchstens
   200 Zeichen; ist sie länger, sagt die Karte „Eine Notiz hat höchstens 200 Zeichen.", und der
   Text bleibt im Feld. Eine Notiz nur aus Leerzeichen gilt als keine Notiz.
4. „Speichern" wählen. Die Karte zeigt danach Datum, Notiz und „zuletzt gespeichert von" mit dem
   Namen der Person, die sie gespeichert hat.

Es gibt höchstens eine Wiedervorlage; eine zweite lässt sich nicht daneben setzen. „Ändern" öffnet
Datum und Notiz der vorhandenen, „Speichern" übernimmt die Änderung, und die Karte nennt danach die
Person, die zuletzt gespeichert hat. „Erledigt" entfernt die Wiedervorlage ohne Rückfrage; danach
sagt die Karte wieder „Nichts vorgemerkt.", und man kann eine neue setzen. Die Wiedervorlage gilt
auch an einer stillgelegten Firma: Sie bleibt beim Stilllegen bestehen, und man kann sie dort
setzen, ändern und erledigen.

### Die Seite der Firma

Als erste Karte steht oben die Karte „Wiedervorlage". Darunter stehen Name, Anschrift und Zustand
mit den Tasten „Bearbeiten", „Neuer Ansprechpartner" und „Angebot anlegen". Darunter folgen die Karten „Ansprechpartner",
„Stammdaten" mit den Steuerangaben und „Angebote" mit allen Angeboten an diese Firma, jeweils mit
Titel, Datum, Summe und Status. Als letzte Karte folgt „Verlauf" mit den Einträgen zu dieser Firma.

**Ergebnis:** Die Firma steht in der Übersicht, und ihre Seite zeigt Wiedervorlage,
Ansprechpartner, Stammdaten, Angebote und Verlauf an einer Stelle.

## Angebote

**Zweck:** Ein Angebot hält fest, was einer Firma angeboten wird: einen Titel, eine Beschreibung
und Positionen mit Menge, Einzelpreis und Betrag. Es durchläuft einen Status von „Angelegt" bis
„Abgerechnet", trägt Kommentare und Anlagen und ist die Grundlage jeder Rechnung.

**Einstieg:** Ein neues Angebot entsteht an seiner Firma: auf der Seite der Firma „Angebot
anlegen" wählen. Alle Angebote zeigt die Übersicht in der Schiene unter „Geschäft" und „Angebote",
mit „Titel", „Datum", „Firma", „Status" und „Summe", neueste zuerst. Das Feld „Filter" zeigt nur
die Angebote eines Status oder die stornierten. Ein Klick auf den Titel öffnet das Angebot.

### Angebot anlegen

1. Auf der Seite der Firma „Angebot anlegen" wählen.
2. Den „Titel" eintragen — er ist Pflicht und höchstens 200 Zeichen lang.
3. Unter „Ansprechpartner" wahlweise einen der aktiven Ansprechpartner der Firma wählen.
4. Das Kästchen „Internes Projekt" bleibt für ein Angebot an den Kunden leer.
5. „Anlegen" wählen. fb.crm öffnet die Maske „Angebot bearbeiten".

### Positionen erfassen

1. In der Maske „Angebotsdatum" und wahlweise eine „Beschreibung" eintragen. Neben dem
   Angebotsdatum steht das freiwillige Feld „Gültig bis": der Tag, bis zu dem das Angebot gilt. Es
   darf nicht vor dem Angebotsdatum liegen — sonst speichert fb.crm nicht und sagt am Feld „Gültig
   bis", warum; das gilt auch, wenn nur das Angebotsdatum geändert wird. Ein geleertes Feld entfernt
   die Angabe wieder. Ist der Tag verstrichen, ändert fb.crm nichts am Angebot: Status, Forecast und
   Kennzahlen bleiben, wie sie sind. An einem stornierten Angebot ist das Feld gesperrt.
2. In der Karte „Positionen" „Position hinzufügen" wählen.
3. Je Position „Bezeichnung", „Abrechnung" (Aufwand oder Festpreis), „Menge", „Einheit" (Stunde,
   Personentag oder Pauschal), „Einzelpreis (netto)" und „Leistungsjahr" eintragen, daneben
   wahlweise „Monat" (Voreinstellung „ohne Monat"). Die Tafel „Positionen" zeigt beides in der
   Spalte „Zeitraum", etwa „Februar 2027" oder ohne Monat nur „2027". Die Pfeile an der Position
   verschieben sie nach oben oder unten, das Papierkorbsymbol löscht sie.
4. Unter den Positionen rechnet „Summe (netto)" beim Tippen mit.
5. „Speichern" wählen. Danach steht „Gespeichert." oben in der Maske, und Beträge und Summe stehen
   so da, wie fb.crm sie gespeichert hat. „Zum Angebot" öffnet die Ansicht des Angebots.

Die Ansicht des Angebots zeigt als erste Karte die „Wiedervorlage", darunter Titel, Angaben und
Status, darunter die Beschreibung, die
Karte „Positionen" mit Menge, Einzelpreis, Betrag und der Nettosumme, die Karte „Rechnungen" sowie
die Karten „Anlagen" und „Kommentare". Bei den Angaben steht neben dem „Angebotsdatum" die
„Angebotsnummer", sobald das Angebot eine hat, und „Gültig bis", wenn ein Tag eingetragen ist; die
Nummer bleibt auch an einem internen Projekt sichtbar. „Bearbeiten" führt zurück in die Maske;
Positionen lassen sich in jedem Status ändern.

### Der Status und sein Weg

Ein Angebot an den Kunden geht durch die Status „Angelegt",
„Abgegeben", „Bestellt", „Erledigt" und „Abgerechnet". „Status weiter" setzt es eine Stufe weiter,
„Status zurück" eine zurück; an den Enden fehlt die jeweilige Taste. Eine Rechnung lässt sich
schreiben, sobald das Angebot „Bestellt" ist. In „Angelegt", „Abgegeben" und „Bestellt" steht
außerdem „Stornieren": Nach einer Rückfrage, in der sich ein Grund festhalten lässt, trägt das
Angebot den Zustand „Storniert" und zählt weder im Forecast noch unter „Angebote in Arbeit"; es
bleibt mit Positionen, Kommentaren und Anlagen nachlesbar, und „Storno zurücknehmen" stellt es
wieder her.

Nach dem Storno einer Rechnung sind ihre Mengen am Angebot wieder offen. Stand das Angebot auf
„Abgerechnet" und ist danach etwas offen, steht es wieder auf „Erledigt", gleich aus welchem Status
es auf „Abgerechnet" kam; ist weiter nichts offen, bleibt es auf „Abgerechnet". Ein storniertes
Angebot behält seinen Status.

### Das Angebotsdokument

Zu einem Angebot an den Kunden lässt sich ein Angebotsdokument als PDF erzeugen. Es ist freiwillig:
Ein Angebot ohne Dokument bleibt, wie es ist, und hat keine Angebotsnummer.

1. In der Ansicht des Angebots „Angebotsdokument erzeugen" wählen. Die Taste steht oben bei
   „Bearbeiten".
2. Das PDF liegt danach in der Karte „Anlagen", mit Dateiname und Zeitpunkt, und lässt sich dort
   ansehen und herunterladen wie jede Anlage.

Das Dokument gibt das Angebot so wieder, wie es zuletzt gespeichert wurde: den Absender aus den
eigenen Angaben, die Firma mit ihrer Anschrift als Empfänger und den Ansprechpartner, wenn einer
gewählt ist, die Angebotsnummer, das Angebotsdatum, „Gültig bis", wenn ein Tag eingetragen ist, den
Titel, die Beschreibung, jede Position mit Menge, Einheit, Einzelpreis und Betrag und darunter
Nettosumme, Steuer und Bruttosumme. Der Steuersatz ist der aus den Rechnungseinstellungen.
Leistungsjahr und Monat der Positionen stehen nicht darin. Das Dokument entsteht auf dem
hinterlegten Briefpapier, sonst in der Gestaltung von fb.crm; für Absenderzeile sowie Steuer- und
Bankzeile gelten dieselben Einstellungen wie beim Rechnungsdokument.

Beim ersten Erzeugen bekommt das Angebot seine Angebotsnummer, die nächste aus dem Nummernkreis der
Angebote (siehe „Rechnungseinstellungen", Bereich „Angebot"). Die Ansicht zeigt sie von da an bei
den Angaben. Das Angebot behält die Nummer: Jedes weitere Dokument trägt dieselbe Nummer und liegt
als weitere Anlage neben den früheren; keine frühere wird ersetzt. Der Dateiname entsteht aus der
Nummer, etwa `Angebot-AN-2026-0007.pdf`; mehrere Dokumente desselben Angebots tragen denselben Namen
und unterscheiden sich im Zeitpunkt. Wer eine solche Anlage löscht, ändert die Nummer nicht.

Das Erzeugen ändert den Status nicht, und das Angebot bleibt danach änderbar wie zuvor; ein früher
erzeugtes Dokument ändert sich dadurch nicht. Erzeugen lässt sich in jedem Status. An einem
stornierten Angebot und an einem internen Projekt fehlt die Taste; früher erzeugte Dokumente
bleiben dort als Anlagen erhalten, und die Nummer bleibt sichtbar.

Wann kein Dokument entsteht:

- Ist in den Rechnungseinstellungen der Schalter „Kleinunternehmer nach § 19 UStG" eingeschaltet,
  entsteht kein Angebotsdokument: Die Taste bleibt, aber fb.crm erzeugt nichts und meldet „Im
  Kleinunternehmer-Betrieb entsteht kein Angebotsdokument.". Diese Meldung kommt vor allen anderen
  Gründen und vor der Liste fehlender Angaben. Schon erzeugte Angebotsdokumente bleiben unverändert.
- Hat das Angebot keine Position, ist die Taste gesperrt, und daneben steht „Das Angebot braucht
  mindestens eine Position."
- Sitzt die Firma nicht in Deutschland oder beträgt der Steuersatz der Rechnungseinstellungen 0 %,
  bleibt die Taste, aber fb.crm erzeugt nichts und nennt den Grund. Diese Meldung kommt vor der
  Liste fehlender Angaben.
- Fehlen bei den eigenen Angaben Name oder Anschrift oder bei der Firma Name, Straße und Hausnummer,
  Postleitzahl oder Ort, nennt fb.crm jede fehlende Angabe in einer Liste unter „Für das
  Angebotsdokument fehlen noch Angaben:", mit Verweisen zu „Eigene Angaben" und zur Firma. Fehlende
  Steuer- oder Bankangaben verhindern das Dokument nicht; die Zeile zeigt dann nur das Vorhandene.

In jedem dieser Fälle vergibt fb.crm keine Angebotsnummer und legt keine Anlage ab.

### Kommentare

In der Karte „Kommentare" den Text in das Feld „Neuer Kommentar" schreiben und
„Kommentar speichern" wählen. Ein Kommentar hat höchstens 2.000 Zeichen und steht danach oben in
der Liste. Jeder Kommentar nennt über seinem Zeitpunkt den Namen seines Verfassers. Über das Menü
⋯ am Kommentar lässt er sich bearbeiten oder nach einer Rückfrage löschen.

### Anlagen

In der Karte „Anlagen" „Datei hochladen" wählen und eine Datei auswählen; sie darf
höchstens 25 MB groß sein. Die Anlage steht danach mit Dateiname und Zeitpunkt in der Liste. Das
Augensymbol zeigt ein Bild oder ein PDF in einem Fenster an, das Pfeilsymbol lädt die Datei
herunter, und über das Menü ⋯ lässt sich die Anlage nach einer Rückfrage löschen.

### Wiedervorlage

Mit der Wiedervorlage merkt man sich, wann man bei einem Angebot nachfasst, etwa „Angebot am 15.
nachfassen". Sie besteht aus einem Datum und einer kurzen Notiz und gehört allen gemeinsam. Die
Karte „Wiedervorlage" ist die erste Karte auf der Seite des Angebots, über der Karte mit dem Titel;
ohne Wiedervorlage sagt sie „Nichts vorgemerkt."

1. In der Karte „Wiedervorlage" „Wiedervorlage setzen" wählen.
2. Unter „Datum" den Tag eintragen. Das Datum ist Pflicht und hat keine Uhrzeit; es darf heute, in
   der Zukunft oder in der Vergangenheit liegen. Ohne Datum sagt die Karte „Bitte ein Datum
   angeben."
3. Unter „Notiz" wahlweise einen kurzen Text eintragen. Die Notiz ist einzeilig und hat höchstens
   200 Zeichen; ist sie länger, sagt die Karte „Eine Notiz hat höchstens 200 Zeichen.", und der
   Text bleibt im Feld. Eine Notiz nur aus Leerzeichen gilt als keine Notiz.
4. „Speichern" wählen. Die Karte zeigt danach Datum, Notiz und „zuletzt gespeichert von" mit dem
   Namen der Person, die sie gespeichert hat.

Es gibt höchstens eine Wiedervorlage; eine zweite lässt sich nicht daneben setzen. „Ändern" öffnet
Datum und Notiz der vorhandenen, „Speichern" übernimmt die Änderung, und die Karte nennt danach die
Person, die zuletzt gespeichert hat. „Erledigt" entfernt die Wiedervorlage ohne Rückfrage; danach
sagt die Karte wieder „Nichts vorgemerkt.", und man kann eine neue setzen. Die Wiedervorlage gilt
auch an einem stornierten Angebot und an einem internen Projekt: Sie bleibt bestehen, und man kann
sie dort setzen, ändern und erledigen.

**Ergebnis:** Das Angebot steht mit Titel, Status und seiner Summe in der Übersicht „Angebote" und
auf der Seite seiner Firma.

## Rechnungen

**Zweck:** Eine Rechnung rechnet ab, was aus einem Angebot geleistet wurde — ganz oder in Teilen.
Sie entsteht als Entwurf gegen die Positionen des Angebots, bekommt beim Stellen ihre Nummer aus dem
Nummernkreis und wird damit festgeschrieben. Dazu gehört ein Rechnungsdokument als PDF.

**Einstieg:** An ihrem Angebot: In der Ansicht des Angebots „Rechnung schreiben" wählen. Die Taste
steht, sobald das Angebot „Bestellt" ist und noch etwas offen hat. Alle Rechnungen zeigt die
Übersicht in der Schiene unter „Geschäft" und „Rechnungen", mit „Nummer", „Firma",
„Rechnungsdatum", „Fällig am", „Bezahlt am", „Betrag", „Zustand" und „Dokument". Über der Liste
wählt man zwischen „Alle" (vorgewählt) oder „Überfällig"; siehe „Fälligkeit, überfällige Rechnungen
und Zahlungsdatum". Dort führt „Neue Rechnung" ebenfalls zum Entwurf: Sie zeigt die abrechenbaren
Angebote zur Wahl.

### Entwurf anlegen

1. „Rechnung schreiben" am Angebot oder „Neue Rechnung" in der Übersicht wählen.
2. Unter „Monat der Arbeitszeit" einen Monat wählen, dessen erfasste Stunden die Mengen vorbelegen,
   oder „ohne Arbeitszeit" — dann übernimmt der Entwurf an jeder Position die offene Menge.
3. „Anlegen" wählen (in der Übersicht das Angebot wählen). fb.crm öffnet den Entwurf.

### Teilabrechnung gegen die Angebotspositionen

Der Entwurf zeigt in der Karte „Positionen" jede
Position des Angebots mit „Leistung", „Einheit", „Einzelpreis", „Angeboten", „Abgerechnet" und
„Offen". In der Spalte „Jetzt abrechnen" steht, welche Menge diese Rechnung berechnet; eine Menge
0 lässt die Position aus der Rechnung heraus. So lässt sich ein Angebot über mehrere Rechnungen
abrechnen. Eine Menge über dem Offenen ist erlaubt und wird an der Zeile als Hinweis gezeigt.

### Beträge prüfen

1. In der Karte „Angaben zur Rechnung" „Rechnungsdatum" und „Leistungszeitraum" prüfen; beide sind
   vorbelegt und Pflicht.
2. Unter „Mehrwertsteuer" wählen, ob die Rechnung mit oder ohne Mehrwertsteuer hinausgeht; vorgewählt
   ist „Mit Mehrwertsteuer". Die Gründe für „ohne" stehen unter „Rechnung stellen". Ist in den
   Rechnungseinstellungen der Schalter „Kleinunternehmer nach § 19 UStG" eingeschaltet, gibt es
   diese Auswahl nicht; an ihrer Stelle steht „Die Rechnung wird als Kleinunternehmer ohne
   Mehrwertsteuer gestellt (§ 19 UStG).".
3. Die Mengen in „Jetzt abrechnen" anpassen. „Betrag" je Zeile sowie die Summen rechnen beim Tippen
   mit. Bei „Mit Mehrwertsteuer" stehen dort netto, Steuer und brutto;
   der Steuersatz bei „Mit Mehrwertsteuer" kommt aus den Rechnungseinstellungen. Bei einem Grund
   und im Kleinunternehmer-Betrieb steht dort statt netto, Steuer und brutto eine einzige
   Summenzeile „Gesamtbetrag" mit dem Nettobetrag.
4. „Speichern" hält den Zwischenstand fest, danach steht „Gespeichert." in der Karte.

Ein Entwurf, aus dem nichts werden soll, verschwindet über das Menü ⋯ mit „Entwurf löschen".

### Rechnung stellen

1. Unter „Mehrwertsteuer" prüfen, ob die Rechnung mit oder ohne Mehrwertsteuer hinausgehen soll;
   im Kleinunternehmer-Betrieb entfällt dieser Schritt.
2. „Rechnung stellen" wählen. Die Taste ist gesperrt, solange keine Position eine Menge über 0
   hat.
3. fb.crm speichert ungespeicherte Änderungen und fragt nach, mit dem Betrag, der unten auf der
   Rechnung steht: bei „Mit Mehrwertsteuer" dem Bruttobetrag, bei einem Grund und im
   Kleinunternehmer-Betrieb dem Gesamtbetrag.
4. Die Rückfrage mit „Rechnung stellen" bestätigen.

Die Auswahl „Mehrwertsteuer" hat vier Einträge. Jeder Grund für „ohne" passt nur zu einem Land des
Kunden:

- „Mit Mehrwertsteuer": die Vorgabe, für einen Kunden in Deutschland.
- „Ohne: Geschäftskunde im EU-Ausland": für einen Kunden in einem anderen EU-Land. Bei diesem Grund
  sind die USt-IdNr. des Kunden und die eigene USt-IdNr. Pflicht; die eigene Steuernummer allein
  genügt dann nicht. Ob eine Nummer echt ist, prüft fb.crm nicht.
- „Ohne: Kunde außerhalb der EU": für einen Kunden außerhalb der EU.
- „Ohne: Steuerfreie Bildungsleistung": für einen Kunden in Deutschland, etwa eine
  Bildungseinrichtung, deren Dozent steuerfreie Leistungen abrechnet.

Die Wahl lässt sich ändern, solange die Rechnung ein Entwurf ist; mit dem Stellen ist sie
festgeschrieben. Ändern kann sie, wer Rechnungen bearbeiten darf; ReadOnly sieht sie nur.

Passt der Grund nicht zum Land des Kunden, stellt fb.crm die Rechnung nicht, und die Meldung nennt
Grund und Land, etwa „Der Grund „Kunde außerhalb der EU“ passt nicht zum Land des Kunden
(Österreich).". Eine Rechnung „Mit Mehrwertsteuer" an einen Kunden außerhalb Deutschlands stellt
fb.crm ebenfalls nicht: Die Meldung beginnt mit „Der Kunde sitzt nicht in Deutschland." und
verweist auf die Auswahl „Mehrwertsteuer", unter der ein Grund zu wählen ist. Steht in den
Rechnungseinstellungen ein Steuersatz von 0 %, stellt fb.crm eine Rechnung „Mit Mehrwertsteuer"
nicht; die Meldung nennt „Der Steuersatz beträgt 0 %.". In jedem dieser Fälle bleibt die Rechnung
ein Entwurf.

Im Kleinunternehmer-Betrieb nach § 19 UStG entfällt die Auswahl „Mehrwertsteuer", und jede Rechnung
geht ohne Mehrwertsteuer und mit dem Hinweis nach § 19 UStG hinaus. Ein Grund, der am Entwurf schon
gewählt war, bleibt gespeichert, wirkt aber nicht: Wird der Entwurf jetzt gestellt, trägt die
Rechnung nur den Hinweis und keinen Grund. Nach dem Ausschalten zeigt ein noch nicht gestellter
Entwurf den Grund wieder, und er gilt. Eine Rechnung an einen Kunden außerhalb Deutschlands stellt
fb.crm in dieser Betriebsart nicht; die Meldung beginnt mit „Der Kunde sitzt nicht in
Deutschland.", und die Rechnung bleibt ein Entwurf. Die Meldung „Der Steuersatz beträgt 0 %." kommt
im Kleinunternehmer-Betrieb nicht, auch wenn in den Rechnungseinstellungen 0 % gespeichert sind.

Fehlen danach noch eigene Angaben oder Angaben der Firma, nennt fb.crm sie in einer Liste unter
„Für das Stellen fehlen noch Angaben:", beim Grund „Geschäftskunde im EU-Ausland" auch „USt-IdNr."
(die eigene, unter „Eigene Angaben") und „USt-IdNr. der Firma", und die Rechnung bleibt Entwurf. Die
Meldung zu Land und Steuersatz kommt vor dieser Liste. Beim Stellen bekommt die
Rechnung die nächste Nummer aus dem Nummernkreis der Rechnungseinstellungen; keine Nummer wird
doppelt vergeben. Nummer, Beträge, Steuersatz und Zahlungsziel sind damit festgeschrieben.

### Das Rechnungsdokument

Die gestellte Rechnung zeigt ihren Beleg mit Nummer, Angaben,
Positionen und Summen. Unter „Angaben zur Rechnung" steht bei „Mehrwertsteuer", ob sie mit oder
ohne Mehrwertsteuer gestellt ist, und bei „ohne" der Grund. Bei einer im Kleinunternehmer-Betrieb
gestellten Rechnung steht dort kein Grund, sondern die Betriebsart: „Ohne Mehrwertsteuer —
Kleinunternehmer (§ 19 UStG)". „Herunterladen" gibt das
Rechnungsdokument als PDF heraus, auf dem hinterlegten Briefpapier, sonst in der Gestaltung von
fb.crm. In der Übersicht „Rechnungen" lädt das Symbol in der Spalte „Dokument" dasselbe PDF
herunter. Neben „Herunterladen" stehen „Als bezahlt markieren" und „Abschreiben" für den Ausgang der
Forderung; „Zurück auf gestellt" nimmt beides zurück.

Eine Rechnung ohne Mehrwertsteuer weist keine Steuer aus: In der Ansicht und auf dem Dokument steht
statt netto, Steuer und brutto eine einzige Summenzeile „Gesamtbetrag". Auf dem Dokument steht
direkt darunter der Hinweis ihres Grundes, im Kleinunternehmer-Betrieb der Hinweis nach § 19 UStG:

- „Geschäftskunde im EU-Ausland": „Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)"
- „Kunde außerhalb der EU": „Nicht im Inland steuerbare Leistung"
- „Steuerfreie Bildungsleistung": „Steuerfrei nach § 4 Nr. 21 UStG"
- Kleinunternehmer-Betrieb: „Gemäß § 19 UStG wird keine Umsatzsteuer berechnet (Kleinunternehmer)."

Beim Grund „Geschäftskunde im EU-Ausland" steht zusätzlich die USt-IdNr. des Kunden unter seiner
Anschrift und die eigene USt-IdNr. direkt beim Hinweis, auch auf eigenem Briefpapier mit
abgeschalteter Zeile für Steuer- und Bankangaben. Die Hinweistexte sind vorläufig, bis die
Steuerberatung ihren Wortlaut bestätigt hat.

### Die Bankzeile

Im Fuß des Rechnungsdokuments, auf eigenem Briefpapier in der Zeile über dem
unteren Rand, steht die Bankverbindung aus den eigenen Angaben im Wortlaut
„Bankverbindung: <Kontoinhaber> · IBAN <IBAN> · BIC <BIC>", etwa „Bankverbindung: Manfred Wolff ·
IBAN DE89 3704 0044 0532 0130 00 · BIC COBADEFFXXX". Die IBAN steht in Vierergruppen; ohne BIC
endet die Zeile nach der IBAN. Ein Bankname steht dort nicht. Die Zeile gilt, wie sie beim Stellen
war: Eine spätere Änderung der eigenen Angaben ändert eine gestellte Rechnung nicht.

### E-Rechnung

Jede Rechnung, die fb.crm stellt, ist zugleich eine E-Rechnung im Format ZUGFeRD,
Profil EN 16931. Eine E-Rechnung ist ein PDF, in dem die Rechnungsdaten zusätzlich maschinenlesbar
stecken: Nummer, Datum, Leistungszeitraum, Absender und Kunde mit Anschrift, die Positionen, Netto,
Steuer, Brutto, Zahlungsziel und Bankverbindung. Die Buchhaltung des Kunden übernimmt sie direkt aus
der Datei, statt sie abzutippen. Für Rechnungen zwischen Unternehmen im Inland ist die E-Rechnung
Pflicht. Einen Schalter dafür gibt es nicht, und am Ablauf ändert sich nichts.

Die E-Rechnung sieht aus wie das Rechnungsdokument bisher, mit und ohne eigenes Briefpapier; einen
sichtbaren Hinweis auf die E-Rechnung trägt sie nicht. „Herunterladen" liefert genau diese Datei,
einen zweiten Download gibt es nicht, und archiviert ist dieselbe Datei. Rechnungen, die vor der
Einführung gestellt wurden, behalten ihr Dokument wie bisher, ohne E-Rechnungsdaten. Der Probedruck
auf dem Briefpapier ist keine E-Rechnung, sondern ein gewöhnliches PDF.

Mit eigenem Briefpapier sind die eingebetteten Rechnungsdaten immer vollständig. Ein vollständiges
PDF/A, das Archivformat der E-Rechnung, entsteht aber nur, wenn das Briefpapier seine Schriften
einbettet und seine Farben in RGB anlegt. Beim Export aus dem Grafik- oder Textprogramm also
„Schriften einbetten" und den Farbraum RGB wählen. Ein Briefpapier in CMYK oder mit nicht
eingebetteten Schriften liegt weiter unverändert unter der Rechnung; ein Prüfwerkzeug für PDF/A
meldet dann Verstöße.

Für die Begleitmail eignet sich etwa dieser Satz: „Die angehängte Rechnung ist eine E-Rechnung im
Format ZUGFeRD (EN 16931); die Rechnungsdaten sind maschinenlesbar eingebettet."

### Rechnung stornieren

Eine gestellte Rechnung, die so nicht hätte hinausgehen sollen, etwa an den falschen Kunden, mit
einer falschen Menge oder für einen Auftrag, der doch nicht zustande kam, hebt ein Storno auf.
Storniert wird immer die ganze Rechnung.

1. Auf der Seite der Rechnung das Menü ⋯ öffnen und „Stornieren" wählen. Den Eintrag gibt es nur
   an einer Rechnung im Zustand „Gestellt"; eine bezahlte oder abgeschriebene Rechnung zuerst mit
   „Zurück auf gestellt" zurücknehmen.
2. Die Rückfrage nennt Nummer und Bruttobetrag der Rechnung. Unter „Grund (freiwillig)" lässt sich
   festhalten, warum storniert wird; der Grund steht nur in fb.crm, auf keinem Dokument.
3. Mit „Stornieren" bestätigen. „Abbrechen" ändert nichts und verbraucht keine Nummer.

fb.crm schreibt dazu eine Stornorechnung mit der nächsten Nummer aus dem Nummernkreis und dem Datum
von heute. Sie nennt Nummer und Datum der Ursprungsrechnung und trägt denselben Empfänger, dieselben
Positionen, Steuer und Summen mit Minus. „Herunterladen" gibt sie als PDF heraus, als E-Rechnung wie
jede gestellte Rechnung. Zu einer Rechnung ohne Mehrwertsteuer übernimmt die Stornorechnung Grund und
Hinweis, weist keine Steuer aus und ist ebenfalls eine E-Rechnung. Nur eine Rechnung ohne Grund, die
an einen Kunden außerhalb Deutschlands ging oder 0 % Steuer trägt, etwa eine ältere, bekommt eine
Stornorechnung als gewöhnliches PDF. Die Stornorechnung folgt immer ihrer ursprünglichen Rechnung,
gleich wie der Schalter „Kleinunternehmer nach § 19 UStG" beim Stornieren steht, auch nach einem
Wechsel: Zu einer im Kleinunternehmer-Betrieb gestellten Rechnung trägt sie den Hinweis nach § 19
UStG, weist keine Mehrwertsteuer aus und ist eine E-Rechnung, nie ein gewöhnliches PDF; zu einer mit
Mehrwertsteuer gestellten Rechnung trägt sie deren Steuersatz und Steuer mit Minus. Die
Ursprungsrechnung trägt danach den Zustand
„Storniert", die Stornorechnung steht als eigene Zeile mit dem Zustand „Stornorechnung" in der
Übersicht „Rechnungen". Beide Seiten nennen einander mit Nummer und Datum, führen zueinander und
zeigen den Grund des Stornos. Die Mengen der stornierten Rechnung sind am Angebot wieder offen und lassen sich
neu abrechnen. Das Storno lässt sich nicht zurücknehmen; „Als bezahlt markieren", „Abschreiben" und
„Zurück auf gestellt" gibt es an beiden Rechnungen nicht mehr.

Fehlt für die Stornorechnung eine eigene Angabe, nennt fb.crm sie in der Rückfrage unter „Für das
Stornieren fehlen noch Angaben:", und die Rechnung bleibt „Gestellt". Trägt schon eine andere
Rechnung die nächste Nummer, sagt die Meldung das wie beim Stellen.

### Fälligkeit, überfällige Rechnungen und Zahlungsdatum

Jede von fb.crm gestellte Rechnung hat eine Fälligkeit: das Rechnungsdatum plus das beim Stellen
festgeschriebene Zahlungsziel in Tagen. Sie passt zur Frist auf dem Rechnungsdokument; bei einem
Zahlungsziel von 0 Tagen ist sie das Rechnungsdatum selbst. Die Übersicht „Rechnungen" zeigt sie in
der Spalte „Fällig am", auch an bezahlten und abgeschriebenen Rechnungen. Bei einem Entwurf, einer
Stornorechnung und einer nachgetragenen Rechnung bleibt die Spalte leer: Eine nachgetragene Rechnung
hat keine Fälligkeit und ist nie überfällig.

Überfällig ist eine Rechnung im Zustand „Gestellt", deren Fälligkeit vor heute liegt. Am
Fälligkeitstag selbst ist sie noch nicht überfällig. „Heute" ist der Kalendertag nach deutscher
Zeit, für alle Personen gleich, gleich wo sie sitzen; jede Ansicht zeigt den Stand beim Öffnen. Eine
bezahlte oder abgeschriebene Rechnung und ein Entwurf sind nie überfällig. In der Spalte „Zustand"
trägt eine überfällige Rechnung statt „Gestellt" das Kennzeichen „Überfällig" in Rosé mit eigenem
Symbol, einer Uhr mit Ausrufezeichen.

Über der Übersicht steht die Wahl „Alle" oder „Überfällig". „Überfällig" zeigt nur die überfälligen
Rechnungen; gibt es keine, steht dort „Keine Rechnung ist überfällig.". Die Wahl steht in der
Adresse der Seite und bleibt beim Neuladen und beim Weitergeben des Verweises erhalten.

Die Spalte „Bezahlt am" zeigt das Zahlungsdatum einer bezahlten Rechnung. Ohne Zahlungsdatum bleibt
sie leer, auch bei Rechnungen, die schon vor der Einführung des Zahlungsdatums als bezahlt markiert
waren.

Die Seite einer gestellten Rechnung nennt unter „Angaben zur Rechnung" in jedem Zustand „Fällig am"
mit dem Datum, wie die Spalte der Übersicht; an einer Stornorechnung steht keine Fälligkeit. Ist die
Rechnung überfällig, steht daneben das Kennzeichen „Überfällig" und seit wie vielen Tagen, etwa
„seit 1 Tag" am Tag nach der Fälligkeit oder „seit 12 Tagen".

„Als bezahlt markieren" fragt in einem Dialog nach dem Zahlungsdatum, bevor die Rechnung bezahlt
ist. Das Feld „Zahlungsdatum" ist mit heute nach deutscher Zeit vorbelegt und Pflicht. Es darf nicht
vor dem Rechnungsdatum und nicht in der Zukunft liegen; der Tag des Rechnungsdatums und heute sind
erlaubt. Ein anderes Datum nimmt fb.crm nicht an: Die Rechnung bleibt „Gestellt", und die Meldung am
Feld sagt, warum. Danach nennt die Seite das Zahlungsdatum als „Bezahlt am". „Zurück auf gestellt"
entfernt es; wird die Rechnung danach wieder als bezahlt markiert, fragt fb.crm neu, wieder mit
heute vorbelegt. Ändern lässt sich ein Zahlungsdatum nur auf diesem Weg. Rechnungen, die schon vor
der Einführung des Zahlungsdatums als bezahlt markiert waren, bleiben bezahlt und ohne
Zahlungsdatum; ihre Seite zeigt an seiner Stelle nichts.

Das Zahlungsdatum wird nur angezeigt. An den Zahlen ändert sich nichts: Startseite, Forecast und
Jahresabschlüsse rechnen weiter nach dem Rechnungsdatum, gleich welches Zahlungsdatum angegeben ist.

### Zahlungserinnerung

Ist eine gestellte Rechnung überfällig und das Geld noch nicht da, schreibt fb.crm dem Kunden eine
freundliche Zahlungserinnerung als PDF.

1. Die Seite der Rechnung öffnen. Die Taste „Zahlungserinnerung erzeugen" steht neben
   „Herunterladen", aber nur an einer überfälligen Rechnung und nur für C-Level und Employee. Am
   Fälligkeitstag selbst, an Entwürfen, an bezahlten, abgeschriebenen und stornierten Rechnungen,
   an Stornorechnungen und an nachgetragenen Rechnungen gibt es sie nicht.
2. „Zahlungserinnerung erzeugen" wählen. Eine Rückfrage gibt es nicht; solange fb.crm erzeugt, ist
   die Taste gesperrt.
3. Unter der Kopfkarte erscheint die Karte „Zahlungserinnerungen" mit dem neuen Eintrag, ohne dass
   die Seite neu lädt. „Ansehen" zeigt das PDF in einem Fenster, „Herunterladen" lädt es herunter.

Die Zahlungserinnerung trägt die Überschrift „Zahlungserinnerung" und das Datum von heute. Sie
nennt den Absender aus den eigenen Angaben, wie sie heute gelten, den Empfänger so, wie er an der
Rechnung festgeschrieben ist, Nummer und Datum der Rechnung, ihre Fälligkeit und ihren Bruttobetrag
als offenen Betrag. Sie bittet um Zahlung bis zu einem Datum 7 Tage nach dem Datum der Erinnerung,
auch wenn es auf ein Wochenende fällt. Der Text ist fest und nicht zu ändern; Anrede und Gruß sind
dieselben wie auf dem Rechnungsdokument, und er sagt, dass die Erinnerung gegenstandslos ist, falls
inzwischen gezahlt wurde. Positionen, Nettosumme und Steuer stehen nicht darin. Briefpapier und die
Steuer- und Bankzeile gelten wie beim Rechnungsdokument, mit den Einstellungen und der
Bankverbindung von heute. Die Zahlungserinnerung ist ein gewöhnliches PDF, keine E-Rechnung.

Sie hat keine eigene Nummer und verbraucht keine Rechnungsnummer; ihr Dateiname nennt die Nummer der
Rechnung und das Datum, etwa `Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf`. Zu derselben Rechnung
lässt sich mehrmals erinnern, auch am selben Tag: Jede Erinnerung steht als eigener Eintrag mit Datum
und Uhrzeit in der Karte, die neueste zuoberst. Abgelegte Erinnerungen lassen sich weder ändern noch
löschen, und jedes Herunterladen liefert dasselbe Dokument. Sie bleiben in der Karte, auch wenn die
Rechnung später bezahlt, abgeschrieben oder storniert wird; die Taste gibt es dann nicht mehr. Die
Rechnung selbst bleibt unverändert: Zustand, Beträge, Rechnungsdokument und Fälligkeit bleiben, wie
sie sind, und die Rechnung bleibt überfällig seit ihrer ursprünglichen Fälligkeit.

In der Übersicht „Rechnungen" steht bei einer überfälligen Rechnung mit Zahlungserinnerung unter
dem Kennzeichen „Überfällig" die kleine Zeile „erinnert am" mit dem Datum der letzten Erinnerung.
Bei einer Rechnung, die nicht überfällig ist, steht dort nichts, auch wenn sie früher erinnert
wurde; eine eigene Spalte gibt es nicht.

Fehlen in den eigenen Angaben Name, Anschrift oder Bankverbindung, entsteht keine Erinnerung; fb.crm
nennt unter „Für die Zahlungserinnerung fehlen noch Angaben:" jede fehlende Angabe und führt zu
„Eigene Angaben". Scheitert das Erzeugen aus einem anderen Grund, sagt eine Meldung das, und man
wählt die Taste erneut.

### Eine gestellte Rechnung ändert sich nicht mehr

Sie lässt sich weder bearbeiten noch löschen.
Der Weg zurück ist ein Storno, siehe „Rechnung stornieren".

**Ergebnis:** Die Rechnung steht mit Nummer, Betrag und Zustand „Gestellt" in der Übersicht
„Rechnungen", in der Karte „Rechnungen" ihres Angebots, und ihr PDF lässt sich herunterladen.

## Startseite

**Zweck:** Die Startseite zeigt den Geschäftsstand auf einen Blick: welche Wiedervorlagen fällig
sind, was in Arbeit ist, was noch nicht abgerechnet ist, welche Rechnungen offen sind und was im
gewählten Zeitraum abgerechnet wurde. Die Zahlen laufen dort aus Angeboten, Arbeitszeit und
Rechnungen zusammen; entstanden sind sie an diesen Stellen, die Startseite zeigt sie nur.

**Einstieg:** Nach der Anmeldung landet man auf der Startseite „Start" unter der Adresse `/`.

### Geschäftsstand lesen

1. Ganz oben, über den Kennzahlen, steht die Karte „Wiedervorlagen". Sie zeigt alle Wiedervorlagen
   an Angeboten und Firmen, deren Datum heute ist oder zurückliegt: den Stand von heute in der
   eigenen Ortszeit beim Öffnen der Startseite, gleich welcher Zeitraum gewählt ist. Die älteste
   steht oben, bei gleichem Datum die zuerst gespeicherte. Jede Zeile nennt das Datum, das Angebot
   mit Titel und Firma (ein internes Projekt nur mit Titel) oder die Firma mit ihrem Namen, die
   Notiz und die Person, die die Wiedervorlage zuletzt gespeichert hat; ein Klick auf die Zeile
   führt zur Seite des Angebots oder der Firma. „Erledigt" in der Zeile erledigt die Wiedervorlage,
   ohne die Seite zu öffnen, und die Zeile verschwindet. Hat inzwischen jemand die Wiedervorlage
   geändert oder erledigt, wird „Erledigt" abgewiesen, und die Meldung nennt, wer es wann war;
   „Neu laden" zeigt danach, was jetzt fällig ist. Ist nichts fällig, sagt die Karte „Heute ist
   nichts fällig." ReadOnly sieht die Karte ohne die Taste „Erledigt".
2. Oben in der Karte „Start" einen Zeitraum wählen, einen Monat oder ein ganzes Jahr. Der Zeitraum
   steht danach in der Adresse.
3. Die Kennzahlen lesen: „Angebote in Arbeit", „Noch nicht abgerechnet", „Offene Rechnungen" und
   „Abgerechnet". Unter jeder Kennzahl steht in einer eigenen Karte, woraus sie entstanden ist.
   „Offene Rechnungen" und „Angebote in Arbeit" zeigen den Stand von heute, unabhängig vom
   gewählten Zeitraum; „Abgerechnet" zählt nach Rechnungsdatum, nicht nach Zahlungseingang.
   Die Kachel „Offene Rechnungen" nennt unter der Zahl der Rechnungen die Zeile „davon überfällig"
   mit dem Nettobetrag der überfälligen Rechnungen, 0,00 € ohne Überfälliges. Auch „davon überfällig"
   zeigt den Stand von heute, gleich welcher Zeitraum oben gewählt ist.
   Die Liste der offenen Rechnungen darunter nennt je Rechnung „Fällig am" und trägt an einer
   überfälligen Rechnung das Kennzeichen „Überfällig". Die überfälligen stehen oben, die älteste
   Fälligkeit zuerst, darunter die übrigen offenen Rechnungen. Bei einer nachgetragenen Rechnung
   bleibt „Fällig am" leer; sie ist nie überfällig.
4. Bei einem gewählten Jahr nennt die Karte „Abgerechnet" die Monate des Jahres mit „Rechnungen",
   „Netto", „Brutto" und „Offen". „Zu den Rechnungen" führt zur Übersicht „Rechnungen".
5. Die Karte „Forecast" zeigt je Jahr, was „Zugesagt" und was „Angeboten" ist, mit der „Summe".
   Ein Jahr lässt sich aufklappen und nennt dann die noch offenen Positionen mit ihrem Restbetrag.
   Aufgeklappt stehen die Positionen nach Monat, der früheste zuerst, und Positionen ohne Monat
   am Ende des Jahres. Die Spalte „Monat“ vor „Position“ nennt den Monat und bleibt bei einer
   Position ohne Monat leer.

Eine Stornorechnung zählt in „Abgerechnet" mit Minus im Monat und Jahr ihres eigenen Datums, die
stornierte Rechnung weiter mit ihrem Betrag im Monat ihres Rechnungsdatums; liegen beide im selben
Monat, heben sie sich in dessen Summe auf. In der Zahl der Rechnungen und in der Spalte „Rechnungen"
der Monate zählt die Stornorechnung als eigene Rechnung. Weder die stornierte Rechnung noch die
Stornorechnung zählt zu „Offene Rechnungen" oder in der Spalte „Offen".

**Ergebnis:** Man sieht ohne weiteren Weg, wie das Geschäft im gewählten Zeitraum steht und was
noch zu erwarten ist.

## Arbeitszeit

**Zweck:** Die Arbeitszeit hält fest, wann an welcher Angebotsposition gearbeitet wurde, über alle
Angebote hinweg, nach Monaten. Die erfassten Stunden eines Monats belegen später die Mengen einer
Rechnung vor.

**Einstieg:** In der Schiene unter „Geschäft" „Arbeitszeit" wählen. Die Ansicht zeigt den
laufenden Monat; „Vorheriger Monat" und „Nächster Monat" neben dem Namen des Monats wechseln ihn.

### Eintrag anlegen

1. „Zeit erfassen" wählen.
2. „Tag", „von", „bis" und die „Position" des Angebots angeben, an der gearbeitet wurde.
3. „Speichern" wählen.

### Eintrag ändern

In der Zeile des Eintrags die Zeitspanne wählen; es öffnet sich dieselbe Maske
mit den bisherigen Werten. Löschen steht im Menü ⋯ der Zeile unter „Löschen".

**Ergebnis:** Der Eintrag steht unter seinem Tag mit „Zeit", „Dauer" und „Position"; Tagessumme
und Monatssumme rechnen ihn mit.

### Wer welche Zeiten sieht

Jeder Eintrag gehört einer Person. Ein Employee sieht und pflegt nur
die eigenen Zeiten. Ein C-Level sieht zunächst die eigenen Zeiten, schaltet oben in der Ansicht auf
eine andere Person oder auf „Alle" um, ändert und löscht jeden Eintrag und wählt beim Erfassen die
Person, für die die Zeit gilt. ReadOnly sieht beim Öffnen „Alle", kann ebenso umschalten und ändert
nichts. Bei „Alle" steht an jedem Eintrag der Name der Person.

### Überschneidungen

Überschneidungen prüft fb.crm je Person: Dieselbe Zeit für zwei Personen ist
erlaubt, für eine Person nicht. Dann speichert fb.crm den Eintrag nicht und nennt den
kollidierenden Eintrag.

## Jahresabschlüsse

**Zweck:** Ein Jahresabschluss fasst ein Jahr zusammen: Einnahmen, Umsatzsteuer, Umsatz je Kunde,
die Bilanz der Angebote und die Arbeitszeit. Er ist eine Auswertung, keine Buchhaltung.

**Einstieg:** In der Schiene unter „Geschäft" „Jahresabschlüsse" wählen. Die Übersicht nennt je
Jahr „Einnahmen netto", „Rechnungen" und „Annahmequote", das jüngste Jahr zuerst; das laufende
trägt den Hinweis „läuft noch". Ein Jahr erscheint, sobald es eine gestellte Rechnung, ein
abgegebenes Angebot oder auch nur eine Stornorechnung hat.

### Abschluss eines Jahres ansehen

1. In der Übersicht das Jahr wählen.
2. Oben stehen „Einnahmen netto", „Einnahmen brutto" und „Enthaltene Umsatzsteuer". Gezählt wird
   nach Rechnungsdatum, nicht nach Zahlungseingang.
3. Darunter folgen die Karten „Rechnungen", „Umsatzsteuer je Steuersatz" (bei mehr als einem
   Steuersatz oder sobald im Jahr eine Rechnung ohne Mehrwertsteuer steht), „Umsatz je Kunde" mit dem Anteil am Jahresumsatz, „Angebote" mit abgegebenen,
   angenommenen und offenen Angeboten samt Annahmequote, und „Arbeitszeit" mit Kundenarbeit,
   internen Projekten und dem Erlös je Stunde.

Lässt sich eine Kennzahl nicht berechnen, steht ein Strich und daneben der Grund.

In der Karte „Umsatzsteuer je Steuersatz" haben Rechnungen ohne Mehrwertsteuer je Grund eine eigene
Zeile, beschriftet mit dem Namen des Grundes, etwa „Kunde außerhalb der EU", mit der Nettosumme
dieser Rechnungen und 0,00 € Umsatzsteuer. Die Zahlen oben zählen sie mit, brutto gleich netto.
Im Kleinunternehmer-Betrieb gestellte Rechnungen stehen in der Zeile „Kleinunternehmer (§ 19 UStG)",
als letzte der Zeilen ohne Mehrwertsteuer; die Karte erscheint schon, wenn im Jahr nur eine solche
Rechnung steht. In einem Jahr mit Wechsel steht die Zeile neben der Zeile des Steuersatzes.

Eine Stornorechnung zählt im Jahr ihres Datums mit Minus: in „Einnahmen netto", „Einnahmen brutto",
„Enthaltene Umsatzsteuer", „Umsatzsteuer je Steuersatz" (zu einer Rechnung ohne Mehrwertsteuer in
der Zeile ihres Grundes beziehungsweise in „Kleinunternehmer (§ 19 UStG)"), „Umsatz je Kunde" und
im Erlös je Stunde,
der mit denselben Einnahmen netto rechnet wie der Kopf der Seite. Sind die Einnahmen netto eines
Jahres dadurch negativ, ist es auch der Erlös je Stunde. In der Karte „Rechnungen" zählen die
stornierte Rechnung und die Stornorechnung je einmal in „Gestellt", im Jahr ihres jeweiligen Datums,
und keine von beiden in „davon heute offen" oder „davon abgeschrieben". In der Übersicht zählt die
Stornorechnung mit Minus in „Einnahmen netto" und als eine Rechnung in „Rechnungen". Ein Storno im
Folgejahr ändert die Zahlen des Vorjahres nicht.

**Ergebnis:** Man sieht die Zahlen eines Jahres zusammen auf einer Seite.

## Nachgetragene Rechnungen

**Zweck:** Rechnungen, die außerhalb von fb.crm entstanden sind, etwa vor seiner Einführung,
lassen sich mit ihren Eckdaten nachtragen. So erscheinen sie in der Übersicht, auf der Startseite
und in den Jahresabschlüssen.

**Einstieg:** In der Schiene unter „Geschäft" „Rechnungen" wählen, dort „Rechnung nachtragen".

### Rechnung nachtragen

1. Unter „Kunde suchen" die Firma suchen und unter „Kunde" wählen; auch eine stillgelegte Firma
   steht zur Wahl.
2. „Rechnungsnummer", „Rechnungsdatum", „Nettobetrag" und „Bruttobetrag" angeben, die Beträge in
   Euro, so wie auf der Rechnung.
3. Optional unter „Originalrechnung (PDF)" das PDF der Rechnung wählen.
4. „Anlegen" wählen.

### Bearbeiten

In der Ansicht der nachgetragenen Rechnung „Bearbeiten" wählen, Angaben ändern und
„Speichern" wählen. Eine neue Datei ersetzt das hinterlegte PDF, „Hinterlegtes PDF entfernen"
nimmt es heraus. Anders als eine gestellte Rechnung bleibt eine nachgetragene in jedem Zustand
änderbar und lässt sich über das Menü ⋯ mit „Löschen" entfernen. „Als bezahlt markieren",
„Abschreiben" und „Zurück auf gestellt" stehen wie bei jeder Rechnung bereit.

„Als bezahlt markieren" fragt auch hier im Dialog nach dem Zahlungsdatum, mit heute vorbelegt,
Pflicht, nicht vor dem Rechnungsdatum und nicht in der Zukunft; die Ansicht nennt es danach als
„Bezahlt am". Eine nachgetragene Rechnung hat keine Fälligkeit und ist nie überfällig; ihre Ansicht
nennt keine. An einer bezahlten nachgetragenen Rechnung wird ein Rechnungsdatum nach dem
Zahlungsdatum nicht gespeichert: Die Maske sagt am Feld „Rechnungsdatum", dass das Rechnungsdatum
nicht nach dem Zahlungsdatum liegen darf, und die Eingaben bleiben stehen. Kunde, Nummer und Beträge
lassen sich weiter ändern. Wer das Datum trotzdem ändern will, nimmt die Rechnung erst mit „Zurück
auf gestellt" zurück.

**Ergebnis:** Die nachgetragene Rechnung steht in der Übersicht „Rechnungen" und ist dort am
Zeichen „nachgetragen" neben ihrem Zustand zu erkennen.

## Mitarbeitende und Rollen

**Zweck:** fb.crm wird von einer Firma mit mehreren Personen genutzt. Jede Person meldet sich mit
einem eigenen Konto an, und die Rolle des Kontos bestimmt, was sie darf. Konten verwaltet ein
C-Level in der Ansicht „Mitarbeitende".

**Einstieg:** Im Fuß der Schiene „Mitarbeitende" wählen. Die Ansicht steht nur einem C-Level
offen. Sie listet jedes Konto mit Namen, E-Mail-Adresse, Rolle und Zustand, „Aktiv" oder
„Stillgelegt".

### Konto anlegen

1. „Neues Konto" wählen.
2. „E-Mail-Adresse" und „Name" angeben und unter „Rolle" C-Level, Employee oder ReadOnly wählen.
   Alle drei Angaben sind Pflicht; eine Rolle ist nicht vorgewählt.
3. „Anlegen" wählen.

Die neue Person erhält eine Begrüßungsmail mit der Adresse von fb.crm und meldet sich dort mit
ihrer Adresse und dem Code aus der Mail an, wie unter „Erste Schritte" beschrieben. Ist der
Mailversand nicht eingerichtet, sagt die Maske nach dem Anlegen, dass keine Begrüßungsmail
hinausging; dann gibt man der Person selbst Bescheid. Eine Adresse, die schon ein anderes Konto
trägt, auch ein stillgelegtes, weist die Maske am Feld „E-Mail-Adresse" ab, gleich in welcher
Schreibweise.

### Konto ändern

In der Zeile des Kontos über das Menü ⋯ „Bearbeiten" wählen, Adresse, Namen oder
Rolle ändern und „Speichern" wählen. Die Änderung wirkt sofort, auch für eine Person, die gerade
angemeldet ist. Nach einer neuen Adresse ist die Person abgemeldet und meldet sich mit der neuen
Adresse wieder an.

### Stilllegen

Wer ausscheidet, dessen Konto wird stillgelegt, nicht gelöscht. Über das Menü ⋯
„Stilllegen" wählen und die Rückfrage bestätigen. Die Person ist sofort abgemeldet und kann sich
nicht mehr anmelden; ihre Kommentare am Angebot bleiben mit ihrem Namen stehen.

### Wieder aktivieren

Über das Menü ⋯ eines stillgelegten Kontos „Wieder aktivieren" wählen. Die
Person meldet sich danach wieder mit ihrer Adresse an.

### Was jede Rolle darf

- C-Level darf alles: Kunden, Angebote, Rechnungen und Arbeitszeit bearbeiten, die eigenen Angaben,
  die Rechnungseinstellungen und die Einstellungen der Angebote ändern und in „Mitarbeitende" Konten
  verwalten. Auch den Schalter „Kleinunternehmer nach § 19 UStG" speichert nur ein C-Level.
- Employee darf alles Fachliche: Kunden, Angebote und Rechnungen anlegen und ändern, Rechnungen
  stellen und die Arbeitszeit bedienen. „Mitarbeitende", „Eigene Angaben" und „Administration"
  stehen einem Employee nicht offen.
- C-Level und Employee erzeugen Angebotsdokumente.
- ReadOnly liest alles, auch die eigenen Angaben, die Rechnungseinstellungen und die Einstellungen
  der Angebote, und ändert nichts. Den Schalter „Kleinunternehmer nach § 19 UStG" sieht ReadOnly mit
  seinem Stand, bedienen kann ReadOnly ihn nicht.
  „Mitarbeitende" steht ReadOnly nicht offen. Bei Firmen, Angeboten, Rechnungen und in der
  Arbeitszeit fehlen ReadOnly die Tasten zum Anlegen, Ändern, Stellen, Stornieren, Hochladen,
  Kommentieren, Schreiben im Verlauf, Setzen, Ändern und Erledigen der Wiedervorlage und „Zeit
  erfassen"; ReadOnly sieht die Wiedervorlage aber. Anlagen und Rechnungen lassen sich weiter
  ansehen und herunterladen. Auch „Angebotsdokument erzeugen" fehlt ReadOnly; vorhandene
  Angebotsdokumente lädt ReadOnly in der Karte „Anlagen" herunter. ReadOnly storniert keine Rechnung, sieht aber stornierte Rechnungen,
  Stornorechnungen und den Grund. ReadOnly erzeugt keine Zahlungserinnerung, sieht aber die Karte
  „Zahlungserinnerungen" und lädt vorhandene Erinnerungen herunter.

### Der letzte C-Level

Es bleibt immer mindestens ein aktiver C-Level. Das letzte aktive
C-Level-Konto lässt sich weder stilllegen noch auf eine andere Rolle setzen; fb.crm sagt dann „Es
muss mindestens ein aktiver C-Level bleiben." Das gilt auch für das eigene Konto: Ein C-Level darf
sich selbst stilllegen oder herabstufen, solange ein anderer aktiver C-Level bleibt.

**Ergebnis:** Jede Person der Firma hat ein eigenes Konto mit der passenden Rolle, und wer
ausgeschieden ist, kommt nicht mehr hinein.
