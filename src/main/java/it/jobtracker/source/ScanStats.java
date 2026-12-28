package it.jobtracker.source;

/** Contatori di una singola importazione. */
public final class ScanStats {
    private int pages;
    private int accepted;
    private int rejected;
    private int warnings;

    void pageRead() { pages++; }
    void classified(boolean current) {
        if (current) accepted++;
        else rejected++;
    }
    void missingDate() { warnings++; }

    public int pages() { return pages; }
    public int analyzed() { return accepted + rejected + warnings; }
    public int accepted() { return accepted; }
    public int rejected() { return rejected; }
    public int warnings() { return warnings; }
}
