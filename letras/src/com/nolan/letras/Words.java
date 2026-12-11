package com.nolan.letras;

/**
 * Words with a picture at assets/img/<word>.png. Several words may share a starting letter. Keep them at 8
 * letters or fewer so the tiles fit on two rows in Monte a Palavra.
 */
public class Words {
    public static final String[] LIST = {
        "ABELHA", "ABACAXI", "ANEL", "BOLA", "BANANA", "BALEIA", "CASA", "CARRO", "CAVALO", "COBRA",
        "DADO", "DENTE", "ESCOLA", "ESTRELA", "ELEFANTE", "FOGO", "FLOR", "FORMIGA", "GATO", "GIRAFA",
        "ILHA", "JOGO", "LUA", "LIVRO", "LARANJA", "LOBO", "MACACO", "MOTO", "MELANCIA", "NUVEM",
        "NAVIO", "OVO", "OLHOS", "OVELHA", "PATO", "PEIXE", "PIZZA", "PORCO", "QUEIJO", "RATO",
        "ROSA", "ROBO", "SAPO", "SOL", "TREM", "TOMATE", "UVA", "URSO", "VACA", "VASSOURA", "ZEBRA"};

    /** Same starting letter, or C and Q (CASA, QUEIJO: both a "k" sound), so never offer them together. */
    public static boolean sameSound(char a, char b) {
        return a == b || (a == 'C' && b == 'Q') || (a == 'Q' && b == 'C');
    }
}
