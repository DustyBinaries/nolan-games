package com.nolan.snakeletras;

/** One word per starting letter. The picture for a word is assets/img/<word>.png. */
public class Words {
    public static final String[] LIST = {
        "ABELHA", "BOLA", "CASA", "DADO", "ESCOLA", "FOGO", "GATO", "ILHA", "JOGO", "LUA", "MACACO",
        "NUVEM", "OVO", "PATO", "QUEIJO", "RATO", "SAPO", "TREM", "UVA", "VACA", "ZEBRA"};

    /** C and Q both start with a "k" sound (CASA, QUEIJO), so never offer them together. */
    public static boolean sameSound(char a, char b) {
        return (a == 'C' && b == 'Q') || (a == 'Q' && b == 'C');
    }
}
