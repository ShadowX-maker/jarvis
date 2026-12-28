package com.jarvis.assistant.security.intel

import com.google.gson.JsonObject
import java.util.Locale

/**
 * Expert-level offline cybersecurity mentor (0 API tokens for core topics).
 * Supports QUICK_VOICE, STUDY_DEEP, and HANDS_ON_LAB explanation depths with ethical boundaries.
 */
object CyberMentorEngine {

    enum class ExplainDepth(val label: String) {
        QUICK_VOICE("Quick"),
        STUDY_DEEP("Deep"),
        HANDS_ON_LAB("Lab")
    }

    val quickTopics: List<String> = listOf(
        "OWASP Top 10", "Wireshark", "Nmap", "SQLi", "XSS", "Autopsy", "IT Act 2000", "CIA Triad"
    )

    private data class TopicCard(
        val title: String,
        val quick: String,
        val deep: String,
        val lab: String
    )

    private val library = listOf(
        TopicCard(
            title = "SQLi (SQL Injection)",
            quick = "SQL Injection mein attacker input box mein SQL commands daal kar database ko trick karta hai — jaise guard ko fake pass dikha kar andar ghusna.",
            deep = "1) Concept: Unsanitized user input gets concatenated into SQL queries.\n2) Example: ' OR '1'='1 bypasses weak login checks.\n3) Exploitation: Attackers dump tables or bypass auth.\n4) Defense: Parameterized queries (PreparedStatement), input validation, least-privilege DB users.\n5) Tool demo: Test safely only on DVWA/bWAPP.",
            lab = "Authorized Lab (DVWA): Set Security=Low -> SQL Injection -> test `1' OR '1'='1` -> switch to PreparedStatement and verify the payload returns zero extra rows."
        ),
        TopicCard(
            title = "OWASP Top 10",
            quick = "OWASP Top 10 web apps ke 10 sabse common security risks ki checklist hai — jaise Broken Access Control, Injection, aur Misconfiguration.",
            deep = "1) A01 Broken Access Control\n2) A02 Cryptographic Failures\n3) A03 Injection (SQLi/XSS/Cmd)\n4) A04 Insecure Design\n5) A05 Security Misconfiguration\n6) Defense: Least privilege, HTTPS/TLS, parameterized queries, dependency audits.\n7) Mobile: Also review OWASP Mobile Top 10 (M1–M10).",
            lab = "Authorized Lab: Spin up OWASP Juice Shop locally in Docker/VM, identify one A01 or A03 flaw, document impact, and write the fix patch."
        ),
        TopicCard(
            title = "Wireshark",
            quick = "Wireshark network packets ka microscope hai — har HTTP/DNS/TCP packet ko live inspect karke anomalies pakadne ke kaam aata hai.",
            deep = "1) Concept: Packet sniffer & protocol analyzer.\n2) Key filters: `dns`, `http.request`, `tls.handshake`, `ip.addr == x.x.x.x`.\n3) Defense use: Detect plaintext creds, rogue DNS responses, or C2 beacons.\n4) Tip: Capture only on networks you own or have explicit permission to monitor.",
            lab = "Authorized Lab: Open a sample `.pcap` file -> filter `dns` -> inspect unusual high-frequency subdomains -> export summary CSV."
        ),
        TopicCard(
            title = "Nmap",
            quick = "Nmap ek network discovery aur port scanner hai — batata hai kaunse hosts online hain aur kaunse ports/services open hain.",
            deep = "1) Flags: `-sn` (ping sweep), `-sV` (service versions), `-sC` (default scripts), `-p-` (all ports).\n2) Defense: Close unused ports, enforce firewall (`iptables`/`ufw`), patch exposed services.\n3) Rule: Scan only your own lab/authorized targets.",
            lab = "Authorized Lab: Run `nmap -sV 127.0.0.1` on your local machine -> list open ports -> disable any unnecessary service."
        ),
        TopicCard(
            title = "Autopsy",
            quick = "Autopsy ek Digital Forensics suite hai jo disk images aur deleted files analyze karke timeline aur evidence artifacts nikaalta hai.",
            deep = "1) Core workflow: Acquire image (`dd`), compute SHA-256 hash for chain of custody, load into Autopsy.\n2) Artifacts: Browser history, EXIF metadata, deleted files, keyword hits.\n3) Tip: Always work on a verified forensic copy, never the original evidence drive.",
            lab = "Authorized Lab: Create a test USB image -> hash with `sha256sum` -> ingest in Autopsy -> recover a test deleted `.txt` file and re-verify hash."
        ),
        TopicCard(
            title = "IT Act 2000",
            quick = "IT Act 2000 India ka main cyber law hai jo electronic records, hacking, identity theft, aur CERT-In reporting rules cover karta hai.",
            deep = "1) Sec 43/66: Unauthorized access & computer damage.\n2) Sec 66C/66D: Identity theft & cheating by personation (phishing/scams).\n3) Sec 70B: CERT-In national nodal agency for incident reporting.\n4) Note: Always follow written authorization before security testing.",
            lab = "Compliance Exercise: Map a simulated phishing incident to applicable IT Act sections and draft a 1-page CERT-In style incident summary."
        ),
        TopicCard(
            title = "CIA Triad",
            quick = "CIA Triad security ki 3 pillars hai: Confidentiality (secret rahe), Integrity (tamper na ho), aur Availability (hamesha accessible rahe).",
            deep = "1) Confidentiality: Encryption (AES-256, TLS), access control.\n2) Integrity: SHA-256 hashes, digital signatures, immutable logs.\n3) Availability: Backups, DDoS protection, failover.\n4) Example: Ransomware attacks Availability + Confidentiality together.",
            lab = "Threat Model Exercise: Pick one app feature and list 1 threat + 1 control for each of C, I, and A."
        )
    )

    fun parseDepth(raw: String): ExplainDepth = when (raw.trim().uppercase(Locale.US)) {
        "STUDY_DEEP", "DEEP" -> ExplainDepth.STUDY_DEEP
        "HANDS_ON_LAB", "LAB" -> ExplainDepth.HANDS_ON_LAB
        else -> ExplainDepth.QUICK_VOICE
    }

    /** Pure-Kotlin mentor explanation engine safe for JVM unit tests. */
    fun explain(topic: String, depth: ExplainDepth = ExplainDepth.QUICK_VOICE): String {
        val lower = topic.lowercase(Locale.US)
        val match = library.firstOrNull { card ->
            val t = card.title.lowercase(Locale.US)
            lower.contains(t.substringBefore(" ")) || t.contains(lower.take(12))
        }
        if (match != null) {
            return when (depth) {
                ExplainDepth.QUICK_VOICE -> match.quick
                ExplainDepth.STUDY_DEEP -> "${match.title}:\n${match.deep}"
                ExplainDepth.HANDS_ON_LAB -> "${match.title} — Lab:\n${match.lab}"
            }
        }
        return when (depth) {
            ExplainDepth.QUICK_VOICE ->
                "'$topic' ek cybersecurity concept hai. Iske attacker view, defense fix, aur real-life example ke liye Deep mode open karo Boss."
            ExplainDepth.STUDY_DEEP ->
                "Topic: $topic\n1) Define the core risk & CIA impact.\n2) How attackers abuse misconfigurations (authorized theory only).\n3) Defensive controls: least privilege, patching, logging, and validation.\n4) Ask Friday with Tavily search for latest CVEs on this topic."
            ExplainDepth.HANDS_ON_LAB ->
                "Authorized Lab Plan for '$topic':\n1) Spin up a local VM / DVWA / Juice Shop.\n2) Observe normal behavior & logs.\n3) Test defensively & apply hardening fix.\n4) Re-test to verify the vulnerability is closed."
        }
    }

    fun toJson(topic: String, depthRaw: String = "QUICK_VOICE"): JsonObject {
        val depth = parseDepth(depthRaw)
        val text = explain(topic, depth)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("topic", topic)
            addProperty("depth", depth.name)
            addProperty("message", text)
        }
    }
}
