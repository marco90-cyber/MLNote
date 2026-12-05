# MLNote

App Android semplice per liste con la spunta "ce l'ho".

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

## Firma

La build usa i Secrets `KEYSTORE_B64`, `KEYSTORE_B64_2`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
Senza, l'APK ha una firma di debug che cambia a ogni build: per aggiornare bisogna disinstallare.
