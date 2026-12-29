package io.jora.keyboard;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;

/** Classify a field before reading any surrounding text or starting a worker. */
final class Field implements InputType {
    final String app,action,actionLabel;
    final boolean discord,discordText;
    final int type,layout,actionId,mode;
    final boolean secret,privateMode,personal,compose,standard,autocorrect,forceAscii,raw,
            email,url,multi,decimal,signed,capsChars,capsWords;
    Field(EditorInfo info,Config cfg){
        app=info.packageName==null?"":info.packageName;
        type=info.inputType;
        int cls=type&TYPE_MASK_CLASS,var=type&TYPE_MASK_VARIATION;
        raw=cls==TYPE_NULL;
        secret=cls==TYPE_CLASS_NUMBER&&var==TYPE_NUMBER_VARIATION_PASSWORD||
                cls==TYPE_CLASS_TEXT&&(var==TYPE_TEXT_VARIATION_PASSWORD||var==TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||
                        var==TYPE_TEXT_VARIATION_WEB_PASSWORD);
        mode=cfg.number("mode/"+app,0);
        privateMode=secret||cfg.yes("incognito")||mode==2;
        email=cls==TYPE_CLASS_TEXT&&(var==TYPE_TEXT_VARIATION_EMAIL_ADDRESS||var==TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS);
        url=cls==TYPE_CLASS_TEXT&&(var==TYPE_TEXT_VARIATION_URI||var==TYPE_TEXT_VARIATION_FILTER);
        layout=cls==TYPE_CLASS_NUMBER?Board.NUMBER:cls==TYPE_CLASS_PHONE?Board.PHONE:
                cls==TYPE_CLASS_DATETIME?Board.DATETIME:Board.TEXT_INPUT;
        forceAscii=secret||(info.imeOptions&EditorInfo.IME_FLAG_FORCE_ASCII)!=0;
        decimal=(type&TYPE_NUMBER_FLAG_DECIMAL)!=0;
        signed=(type&TYPE_NUMBER_FLAG_SIGNED)!=0;
        standard=cls==TYPE_CLASS_TEXT&&!secret&&!url&&!email;
        compose=standard&&!privateMode&&(type&TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0;
        personal=compose&&(info.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)==0;
        discord=DiscordApi.PACKAGE.equals(app);
        // Some chat editors suppress spelling suggestions but still accept ordinary links.
        discordText=discord&&standard&&!privateMode&&(info.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)==0;
        autocorrect=compose&&mode!=1&&(type&TYPE_TEXT_FLAG_AUTO_COMPLETE)==0&&var!=TYPE_TEXT_VARIATION_PERSON_NAME;
        capsChars=(type&TYPE_TEXT_FLAG_CAP_CHARACTERS)!=0;
        capsWords=(type&TYPE_TEXT_FLAG_CAP_WORDS)!=0;
        multi=(type&TYPE_TEXT_FLAG_MULTI_LINE)!=0;
        int id=info.imeOptions&EditorInfo.IME_MASK_ACTION;
        boolean allow=(info.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)==0;
        actionLabel=allow&&info.actionLabel!=null?info.actionLabel.toString():"";
        actionId=allow?(!actionLabel.isEmpty()?info.actionId:id):EditorInfo.IME_ACTION_NONE;
        switch(actionId){
            case EditorInfo.IME_ACTION_NEXT:action="next";break;
            case EditorInfo.IME_ACTION_SEND:action="send";break;
            case EditorInfo.IME_ACTION_SEARCH:action="search";break;
            case EditorInfo.IME_ACTION_DONE:action="done";break;
            case EditorInfo.IME_ACTION_GO:action="right";break;
            case EditorInfo.IME_ACTION_PREVIOUS:action="left";break;
            default:action="enter";
        }
    }
    void show(Board b,Config c){
        b.discordApp=discord;b.discordText=discordText;
        b.bn=c.bn()&&!forceAscii;
        b.secret=secret;b.noData=privateMode||!personal;b.privateMode=privateMode;
        b.forcedAscii=forceAscii;b.input=layout;b.decimal=decimal;b.signed=signed;
        b.action=action;b.actionLabel=actionLabel;b.email=email;b.url=url;b.glideable=compose;
        b.resize();
    }
}
