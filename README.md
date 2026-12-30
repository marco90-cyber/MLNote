# MLNote

App Android semplice per liste con la spunta "ce l'ho" e per note di testo.

<p>
<img src="docs/schermate/01-liste.png" width="200"> <img src="docs/schermate/06-lista.png" width="200"> <img src="docs/schermate/03-note.png" width="200"> <img src="docs/schermate/14-lista-scura.png" width="200">
</p>

- Liste e note, a schede larghe o a griglia, con colore e icona a scelta
- Ricerca in tutte le liste e le note
- Categorie dentro la lista, filtro Tutte / Mancanti / Ce l'ho e ordinamento
- Scorri una voce a destra per spuntarla, a sinistra per eliminarla (con Annulla)
- Widget con una nota sulla Home: si modifica da lì ed è sempre uguale a quella nell'app
- Promemoria con notifica, anche ogni giorno, settimana o mese
- Liste fissate in alto, archivio e cestino (si svuota dopo 30 giorni)
- Aggiornamenti dall'app: scarica e installa l'ultima release
- Colori, tema e interruttori di MLTheme
- Più liste, con contatore "ne hai X su Y"
- Incolla un elenco intero: ogni riga diventa una voce con la spunta
- Sottomenu per qualsiasi voce, con le sue spunte: la voce principale si spunta quando le hai tutte
- Voci spostabili trascinando la maniglia a destra
- Lettura dello scontrino da foto, sul telefono (Google ML Kit): prodotti, quantità e prezzi, con anteprima da correggere
- La voce spuntata resta al suo posto
- Per ogni voce: foto, quantità, prezzo e nota; totale di quello che manca
- Condivisione di una lista come testo
- Backup e ripristino (liste e foto) in un file zip
- Tema condiviso [MLTheme](https://github.com/marco90-cyber/MLTheme)

## Download

L'APK è nelle [Release](https://github.com/marco90-cyber/MLNote/releases). Da Android 8 in su.

## Prove

A ogni push la build prova l'app e ne fotografa le schermate. Nel messaggio del commit:
`[prova]` compila senza pubblicare la release, `[schermate]` aggiorna le immagini in `docs/schermate`.

## Firma

La build usa i Secrets `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
(`KEYSTORE_B64_2` solo se la chiave è divisa in due).
Senza, l'APK ha una firma di debug che cambia a ogni build: per aggiornare bisogna disinstallare.
