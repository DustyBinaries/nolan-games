package com.nolan.bichinho;

/**
 * Words the pet asks for. Each has assets/img/<word>.png and assets/audio/word_<word>.wav.
 * CAT: 0 = food (Comer), 1 = toy (Brincar). GEN: 0 = "o", 1 = "a". MIN: first growth stage that asks for it
 * (0 egg, 1 baby, 2 grown). SHORT: also used for the longer "A BOLA AZUL" phrases of the last stage.
 */
public class Words {
    public static final String[] LIST = {
        "UVA", "OVO", "BANANA", "TOMATE", "PIZZA", "QUEIJO", "LARANJA", "ABACAXI", "MELANCIA",
        "BOLA", "DADO", "MOTO", "PATO", "JOGO", "ROBO", "CARRO", "TREM", "NAVIO", "LIVRO"};
    public static final String[] SYL = {
        "U-VA", "O-VO", "BA-NA-NA", "TO-MA-TE", "PIZ-ZA", "QUEI-JO", "LA-RAN-JA", "A-BA-CA-XI", "ME-LAN-CI-A",
        "BO-LA", "DA-DO", "MO-TO", "PA-TO", "JO-GO", "RO-BO", "CAR-RO", "TREM", "NA-VI-O", "LI-VRO"};
    public static final int[] CAT = {0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1};
    public static final int[] GEN = {1, 0, 1, 0, 1, 0, 1, 0, 1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 0};
    public static final int[] MIN = {0, 0, 0, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1};
    public static final boolean[] LONG = {false, false, false, false, false, true, false, true, true,
        false, false, false, false, false, false, false, false, true, false};

    /** Colors for the last stage ("A BOLA AZUL"): masculine / feminine name and the color. */
    public static final String[] ADJ_M = {"AZUL", "VERDE", "ROSA", "AMARELO", "VERMELHO"};
    public static final String[] ADJ_F = {"AZUL", "VERDE", "ROSA", "AMARELA", "VERMELHA"};
    public static final int[] ADJ_COLOR = {0xFF2E8FE0, 0xFF3FA83A, 0xFFFF6FA0, 0xFFFFD23F, 0xFFE8403A};
}
