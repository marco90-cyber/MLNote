package com.marco.mlnote

import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptTest {
    @Test fun scontrinoTipico() {
        val rows = listOf(
            "SUPERMERCATO ROSSI", "VIA ROMA 1", "P.IVA 01234567890", "DOCUMENTO COMMERCIALE",
            "DESCRIZIONE IVA Prezzo(€)",
            "LATTE UHT 1L 4% 1,29",
            "2 x 0,89",
            "PASTA PENNE 4% 1,78",
            "BISCOTTI 10,00% 2,50 B",
            "SCONTO -0,50",
            "0,350 kg x 9,90 EUR/kg",
            "MELE 4% 3,47",
            "YOGURT 3 X 0,50 1,50",
            "SUBTOTALE 10,04",
            "TOTALE COMPLESSIVO 10,04",
            "PAGAMENTO CONTANTE 20,00"
        )
        assertEquals(
            listOf(
                Bought("LATTE UHT 1L", 1, 129),
                Bought("PASTA PENNE", 2, 89),
                Bought("BISCOTTI", 1, 200),
                Bought("MELE", 1, 347, "0,350 kg x 9,90 EUR/kg"),
                Bought("YOGURT", 3, 50)
            ),
            parseReceipt(rows)
        )
    }

    @Test fun rigeStorteRiunite() {
        val pieces = listOf(
            Piece("PANE", 100f, 100f, 20f, 0.05f), Piece("2,10", 500f, 120f, 20f, 0.05f),
            Piece("UOVA", 100f, 130f, 20f, 0.05f), Piece("1,99", 500f, 150f, 20f, 0.05f)
        )
        assertEquals(listOf("PANE 2,10", "UOVA 1,99"), receiptRows(pieces))
    }
}
