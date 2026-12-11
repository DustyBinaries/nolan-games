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

    /** Syllables of each word in LIST, same order, separated by "-". */
    public static final String[] SYL = {
        "A-BE-LHA", "A-BA-CA-XI", "A-NEL", "BO-LA", "BA-NA-NA", "BA-LEI-A", "CA-SA", "CAR-RO", "CA-VA-LO", "CO-BRA",
        "DA-DO", "DEN-TE", "ES-CO-LA", "ES-TRE-LA", "E-LE-FAN-TE", "FO-GO", "FLOR", "FOR-MI-GA", "GA-TO", "GI-RA-FA",
        "I-LHA", "JO-GO", "LU-A", "LI-VRO", "LA-RAN-JA", "LO-BO", "MA-CA-CO", "MO-TO", "ME-LAN-CI-A", "NU-VEM",
        "NA-VI-O", "O-VO", "O-LHOS", "O-VE-LHA", "PA-TO", "PEI-XE", "PIZ-ZA", "POR-CO", "QUEI-JO", "RA-TO",
        "RO-SA", "RO-BO", "SA-PO", "SOL", "TREM", "TO-MA-TE", "U-VA", "UR-SO", "VA-CA", "VAS-SOU-RA", "ZE-BRA"};

    /** Same starting letter, or C and Q (CASA, QUEIJO: both a "k" sound), so never offer them together. */
    public static boolean sameSound(char a, char b) {
        return a == b || (a == 'C' && b == 'Q') || (a == 'Q' && b == 'C');
    }
}
