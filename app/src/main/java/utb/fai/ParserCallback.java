package utb.fai;

import java.net.URI;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.text.MutableAttributeSet;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLEditorKit;

/**
 * Třída ParserCallback je používána parserem DocumentParser,
 * je implementován přímo v JDK a umí parsovat HTML do verze 3.0.
 * Při parsování (analýze) HTML stránky volá tento parser
 * jednotlivé metody třídy ParserCallback, co nám umožuje
 * provádět s částmi HTML stránky naše vlastní akce.
 */
class ParserCallback extends HTMLEditorKit.ParserCallback {

    /**
     * pageURI bude obsahovat URI aktuální parsované stránky. Budeme
     * jej vyuívat pro resolving všech URL, které v kódu stránky najdeme
     * - předtím, než nalezené URL uložíme do foundURLs, musíme z něj udělat
     * absolutní URL!
     */
    URI pageURI;

    /**
     * depth bude obsahovat aktuální hloubku zanoření
     */
    int depth = 0, maxDepth = 2;

    /**
     * visitedURLs je množina všech URL, které jsme již navtívili
     * (parsovali). Pokud najdeme na stránce URL, který je v této množině,
     * nebudeme jej u dále parsovat
     */
    ConcurrentHashMap<URI, Boolean> visitedURIs;

    /**
     * foundURLs jsou všechna nová (zatím nenavštívená) URL, která na stránce
     * najdeme. Poté, co projdeme celou stránku, budeme z tohoto seznamu
     * jednotlivá URL brát a zpracovávat.
     */
    ConcurrentLinkedQueue<URIinfo> foundURIs;

    /** pokud debugLevel>1, budeme vypisovat debugovací hlášky na std. error */
    int debugLevel = 0;

    /** sdílená tabulka četností slov */
    ConcurrentHashMap<String, AtomicInteger> wordFrequency;

    ParserCallback(
            ConcurrentHashMap<URI, Boolean> visitedURIs,
            ConcurrentLinkedQueue<URIinfo> foundURIs,
            ConcurrentHashMap<String, AtomicInteger> wordFrequency) {
        this.foundURIs = foundURIs;
        this.visitedURIs = visitedURIs;
        this.wordFrequency = wordFrequency;
    }

    /**
     * metoda handleSimpleTag se volá např. u značky <FRAME>
     */
    public void handleSimpleTag(HTML.Tag t, MutableAttributeSet a, int pos) {
        handleStartTag(t, a, pos);
    }

    public void handleStartTag(HTML.Tag t, MutableAttributeSet a, int pos) {
        String href = null;

        if (debugLevel > 1) {
            System.err.println("handleStartTag: " + t.toString() + ", pos=" + pos + ", attribs=" + a.toString());
        }
        if (depth < maxDepth) {
            if (t == HTML.Tag.A)
                href = (String) a.getAttribute(HTML.Attribute.HREF);
            else if (t == HTML.Tag.FRAME)
                href = (String) a.getAttribute(HTML.Attribute.SRC);
        }
        if (href != null) {
            try {
                var uri = pageURI.resolve(href);
                if (!uri.isOpaque() && visitedURIs.putIfAbsent(uri, true) == null) {
                    foundURIs.add(new URIinfo(uri, depth + 1));
                    if (debugLevel > 0) {
                        var threadName = Thread.currentThread().getName();
                        System.err.printf("[%s][d=%d] Adding URI: %s%n", threadName, depth, uri);
                    }
                }
            } catch (Exception e) {
                System.err.println("Nalezeno nekorektní URI: " + href);
                e.printStackTrace();
            }
        }
    }

    /**
     * Zpracování textu stránky - aktualizace četností slov.
     * Dělíme podle ne-písmen (včetně čísel a interpunkce), sjednocujeme na lowercase.
     */
    public void handleText(char[] data, int pos) {
        String text = new String(data);
        String[] tokens = text.toLowerCase().split("[^\\p{L}]+");

        for (String token : tokens) {
            if (token.isEmpty()) continue;
            wordFrequency.compute(token, (k, v) -> {
                if (v == null)
                    return new AtomicInteger(1);
                v.incrementAndGet();
                return v;
            });
        }
    }
}
