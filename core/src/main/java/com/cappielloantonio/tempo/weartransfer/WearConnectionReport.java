package com.cappielloantonio.tempo.weartransfer;

/**
 * Esito della diagnostica telefono → watch (piano 014 §6).
 *
 * Nessun dato sensibile: solo se i servizi ci sono, quanti orologi dichiarano la capability e se
 * uno stato è mai arrivato. Serve a distinguere "non ho inviato" da "ho inviato ma non arriva".
 */
public class WearConnectionReport {

    /** Google Play Services utilizzabile sul telefono. */
    public boolean playServices;

    /** Orologi con la capability `tempo_wear_companion`, raggiungibili adesso. */
    public int nodes;

    /** Nome del primo orologio trovato; `null` se non ce n'è nessuno. */
    public String nodeName;

    /** Vero se il watch ha scritto almeno una volta `/tempo/status`. */
    public boolean statusSeen;

    /** Quando è stato scritto quello stato; 0 se non c'è. */
    public long statusUpdatedAt;
}
