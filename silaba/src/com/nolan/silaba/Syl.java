package com.nolan.silaba;

/** Example words (from assets/img + assets/audio) for syllables; first-syllable matches are preferred. */
public class Syl {
    public static final String CONS = "BCDFGJLMNPRSTVZ", VOW = "AEIOU";
    public static final String[] EX = {
        "BA=BANANA,BALEIA",
        "BE=ABELHA",
        "BO=BOLA",
        "CA=CASA,CAVALO",
        "CI=MELANCIA",
        "CO=COBRA",
        "DA=DADO",
        "DO=DADO",
        "FA=GIRAFA",
        "FO=FOGO",
        "GA=GATO",
        "GI=GIRAFA",
        "GO=FOGO,JOGO",
        "JA=LARANJA",
        "JO=JOGO",
        "LA=LARANJA",
        "LE=ELEFANTE",
        "LI=LIVRO",
        "LO=LOBO",
        "LU=LUA",
        "MA=MACACO",
        "ME=MELANCIA",
        "MI=FORMIGA",
        "MO=MOTO",
        "NA=NAVIO",
        "NU=NUVEM",
        "PA=PATO",
        "PO=SAPO",
        "RA=RATO",
        "RO=ROSA,ROBO",
        "SA=SAPO",
        "SO=URSO",
        "TE=DENTE,ELEFANTE,TOMATE",
        "TO=TOMATE",
        "VA=VACA",
        "VE=OVELHA",
        "VI=NAVIO",
        "VO=OVO",
        "ZA=PIZZA",
        "ZE=ZEBRA",
    };

    /** Example words for a syllable, or null. */
    public static String[] examples(String syl) {
        for (int i = 0; i < EX.length; i++) {
            if (EX[i].startsWith(syl + "=")) return EX[i].substring(3).split(",");
        }
        return null;
    }

    /** Syllables that sound the same are the same answer (CE=SE, CI=SI, GE=JE, GI=JI). */
    public static String sound(String s) {
        if (s.equals("CE")) return "SE";
        if (s.equals("CI")) return "SI";
        if (s.equals("GE")) return "JE";
        if (s.equals("GI")) return "JI";
        return s;
    }
}
