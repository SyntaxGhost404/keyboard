package io.jora.keyboard;

import java.util.*;

/** Deliberately explicit context: the user opens Replies to analyse their copied message. */
final class Replies {
    static List<String> forText(String text,boolean bn){
        if(text.trim().isEmpty())return Collections.emptyList();
        String msg=Writing.key(text.substring(0,Math.min(640,text.length())).trim()).replaceAll("[\\r\\n]+"," ");
        String answers;
        if(msg.matches(".*(thank|cheers|ধন্যবাদ|থ্যাংক).*"))
            answers=bn?"স্বাগতম!|কোনো সমস্যা নেই।|😊":"You're welcome!|No worries|Any time 😊";
        else if(msg.matches(".*(how are you|how.s it going|কেমন আছ|কেমন আছো|কেমন আছেন|কী খবর).*"))
            answers=bn?"ভালো আছি, আপনি?|আমি ভালো আছি।|তুমি কেমন আছো?":"I'm fine, thanks!|Good, how about you?|All good here.";
        else if(msg.matches(".*(good morning|সুপ্রভাত|শুভ সকাল).*"))
            answers=bn?"শুভ সকাল!|সুপ্রভাত 🌞|দিনটা ভালো কাটুক।":"Good morning!|Morning ☀️|Have a lovely day!";
        else if(msg.matches(".*(good night|goodnight|শুভ রাত্রি|শুভরাত্রি).*"))
            answers=bn?"শুভরাত্রি!|ভালো করে ঘুমাও।|কাল কথা হবে।":"Good night!|Sleep well 🌙|Talk tomorrow";
        else if(msg.matches(".*(where are you|on (your|the) way|কোথায়|কোথায়|আসছ).*"))
            answers=bn?"পথে আছি।|একটু দেরি হবে।|বাসায় আছি।":"On my way!|Running a little late|At home";
        else if(msg.matches(".*(sorry|দুঃখিত|সরি).*"))
            answers=bn?"কোনো সমস্যা নেই।|ঠিক আছে।|ব্যাপার না।":"No worries!|It's OK|Thanks for letting me know";
        else if(msg.matches(".*(see you|দেখা হবে|bye|বিদায়).*"))
            answers=bn?"দেখা হবে।|ভালো থেকো।|আবার কথা হবে।":"See you soon!|Take care|Bye 👋";
        else if(msg.matches(".*(birthday|জন্মদিন).*"))
            answers=bn?"অনেক ধন্যবাদ!|ধন্যবাদ ❤️|😊":"Thank you so much!|Thanks ❤️|😊";
        else if(msg.matches(".*(call|ফোন|কল কর).*"))
            answers=bn?"এখনই করছি।|একটু পরে ফোন করব।|এখন ব্যস্ত আছি।":"Calling now|I'll ring you later|I can't talk right now.";
        else if(msg.matches(".*(সালাম|আসসালামু|স্লামালাইকুম|salam|assalamu).*"))
            answers=bn?"ওয়ালাইকুম আসসালাম।|কেমন আছেন?|ভালো আছি।":"Walaikum assalam|How are you?|Hi!";
        else if(msg.matches("(hello|hi|hey|হাই|হ্যালো)\\b.*"))
            answers=bn?"হ্যালো!|কেমন আছো?|হাই 👋":"Hello!|How are you?|Hey 👋";
        else if(msg.contains("?")||msg.contains("কি ")||msg.contains("কী "))
            answers=bn?"হ্যাঁ।|না।|পরে জানাচ্ছি।":"Yes|No|I'll let you know";
        else answers=bn?"ঠিক আছে।|আচ্ছা।|👍":"OK|Sounds good!|👍";
        return Arrays.asList(answers.split("\\|"));
    }
}
