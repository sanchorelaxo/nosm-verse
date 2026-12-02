integer gUseNewParser = TRUE;
string cTestURL = "http://127.0.0.1:8080/ariadne/api/node/";

string cRootNode= "ariadne";

string cSIDName = "session";
string cSSID = "id";
string cServerType = "type";

string cNodeName = "node";
string cNodeId = "id";
string cNodeLabel = "label";

string cAsset = "asset";
string cAssetType = "type";
string cAssetName = "name";
string cAssetTarget = "target";
string cAssetId = "id";

string cLink = "link";
string cLinkLabel = "label";
string cLinkRef = "ref";

list knownItems = []; // make sure to reset these arrays!
list knownSets = [];

list gPlayerList;
list gPlayerRoleList;
list gPlayerAgentKeyList;

// END newParser constants

// ******** GLOBAL VARS ********

vector txtcol = <1,1,1>;
float txtalpha = 1.0;

integer gOffset;
integer gBlock = 5;
string gPage = "node";

integer lh;
integer lhd;
integer lhc;
//key mediakey;
//integer mediamode;
string localtext;

string gNodeLabel;
string gNodeDesc;
string gNodeImage;
string gNodeMedia;
string gTextImageURL;
integer gTextImageSeconds;
string gNodeOptions;
string gSSID;
string gPIVOTEPrefix;

integer gQuickStart=FALSE;
integer gQuickOption=FALSE;

string gStartCommands;
string gEndCommands;
string gResetCommands;

//holodeck stuff
string gScene;
string gShell;

float gSensorRange = 196.0;
float gSoundVolume = 0.8;
string gCurrentSceneStatus;

integer gHolodeckChatChannel = 9993;
integer gHolodeckAPIChannel = -9993;

integer gSignupObjChannel = -8787;

integer gPIVOTEChannel = 687686; // different for each master within 20m - MUST CHANGE ALL OBJECTS
integer gMediaCh = -63342;
integer gStateChannel = -687687; // dedicated controller <-> bracelet handshake
integer gMediaFace = 0;
integer gMediaLink = LINK_THIS;
//integer gFauxIMChannel = -696969; // never gets used as channel, just a mask

integer gPlayerTrackingObjChannel = 603; // bracelet
//integer gQuizChannel = 555;

// newParser globals
string gServerType;
list assetTypes;
list assetNames;
list assetTargets;
list assetValues;
list assetIds;
list assetDisplaces;
list linkLabels;
list linkRefs;

list orderedAssets;

string gServiceUID = "";
string gServicePwd = "";

string gTutorGroupID="";
string gControllerName="";

// configs
integer gShowNodeLabel=FALSE;
string gFilter = "";

string gServiceURL;
string gServicePageURL;
string gHelpURL;
string gMenuURL;
//string gIdleURL;
string gUpdatingURL;
string gQSParserPageURL = "http://127.0.0.1:8080/ariadne/show.html";
string gObjectBox = "PIVOTE Paramedic Equipment Box 1.0";
integer gShowHUD=TRUE;
integer gShowObjects=TRUE;
integer gShowSession=TRUE;

integer gAutoShow = FALSE;
integer gAutoShowTime = 5;
key gUserKey = NULL_KEY;

string gNode = "";
string oldNode = "";
string urlroot;

// A script restarts in default after a load oar or a region restart, so every
// global around it comes back empty. The prim description is the only store
// that travels with the prim inside the archive, so the session identity lives
// there as:  A1|<ssid>|<node>|<user>
string STATE_TAG = "A1";
string gCurrentNode = "";  // node id of the page currently shown
string gMapSlug = "";      // map chosen at the booth; scopes node fetches to /api/map/<slug>/node/
// TRUE while the outstanding node request is a restore. A restore shows the
// card, but it must not re-run the node's actions: node 1 carries the arrival
// scene, and replaying that swap on every reload re-captures this prim and
// restores it again, forever.
integer gRestoring = FALSE;
integer gBraceletSettled = FALSE; // a bracelet answered the restore query
float gStateWait = 2.0;           // seconds to wait for the bracelet on restore


string gCase;
list gOptions;
string gExerciseList = "";

key Rq_getnode;
key Rq_getpage;

list gLoadedScenes = [];  // OAR filenames currently merged into the region
list gSceneQueue = [];    // a node's scene assets, loaded one at a time
list gSceneDisplaces = [];// per-queued-scene displace flag, parallel to gSceneQueue
integer gSceneLoadDisplace = FALSE; // in-flight load is a full displacement
string gSceneNext = "";   // the OAR filename being transitioned to
string gSceneURL;         // base of the scene load/unload endpoints (from config)
key Rq_scene;             // llHTTPRequest handle for scene calls
integer gScenePhase = 0;  // 0 idle, 1 awaiting unload, 2 awaiting load

key Ds_getLine;
key XMLParser_getLine;
string gConfigCard = "pivotecontroller.cfg";
string gXMLConfigCard = "feedparserconstants.cfg";
integer gLine;
integer gXMLParserLine;

key prekey;
key PatientAgentKey;
key PlayerAgentKey;

//string Characters = " !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\]^_`abcdefghijklmnopqrstuvwxyz{|}~";
string Letters= "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
string Numbers = "0123456789";

// ******** END GLOBAL VARS ********

// ******** FUNCTIONS ********

string str_replace(string src, string from, string to){
    return llDumpList2String(llParseStringKeepNulls((src = "") + src, [from], []), to);
}

string getAssetAttribValById(string assetId, string attrib){
    integer nAssets = llGetListLength(assetIds);
    integer i;
    for (i = 0; i < nAssets; i++) {
        if (assetId == llList2String(assetIds,i)){
            if (attrib == "displace"){
                return llList2String(assetDisplaces,i);
            }
            if (attrib == "target"){
                return llList2String(assetTargets,i);
            }else{
                if (attrib == "value"){
                    return llList2String(assetValues,i);
                }else{
                    if (attrib == "name"){
                        return llList2String(assetNames,i);
                    }else{
                        return llList2String(assetTypes,i);
                    }
                }
            }
        }
    }
    return "";
}

string xtraktSeq (string stream, string type, string attrib) {
    string param;
    integer sts = llSubStringIndex(stream, type);

    string chunk =  llGetSubString(stream,sts,-1);
    string attribChunk = llGetSubString(chunk,llStringLength(type),llSubStringIndex(chunk, "/>") - 1);// truncate to front of said caret...
    if (llSubStringIndex(attribChunk, attrib) > -1){
        string myAttribChunk = llGetSubString(attribChunk,llSubStringIndex(attribChunk, attrib + "=\"") + llStringLength(attrib + "=\""),-1);
        param = llGetSubString(myAttribChunk, 0, llSubStringIndex(myAttribChunk, "\"")- 1); // grab everything before the first double-quote
    }else{
        param = "";
    }

   // llWhisper(0, "XMLextractAttribByTag: p:"+param);
    return param;
}

key getKeyforPlayerName(string target){

    key response = NULL_KEY;
    integer nPlayers = llGetListLength(gPlayerList);
    integer j;
    for (j = 0; j < nPlayers; j++) {
        if (llList2String(gPlayerList,j) == target){
            response = (key)llList2String(gPlayerAgentKeyList,j);
        }
    }
    return response;
}

integer OnlyContains(string a, string b){
    integer len = llStringLength(a);
    integer result = FALSE;
    if(len != 0) {
        result = TRUE;
        integer index = 0;
        do {
            string chara = llGetSubString(a,index,index);
            integer posa = llSubStringIndex(b,chara);
            if(posa < 0){
                result = FALSE;
                index = len;
            }
            ++index;
        }
        while(index < len);
    }
    return result;
}

integer IsNumeric(string a){
    return OnlyContains(a,Numbers);
}

integer IsAlpha(string a){
    return OnlyContains(a,Letters);
}

integer IsAlphanumeric(string a){
    return OnlyContains(a,Letters + Numbers);
}

assignSL(string type, string target, string name, string val, integer duration){

    //  Show patient text , a dynamic chart, real-life map, Second Life region on parcel viewer(s)
     if (type == "SLAudio" || type == "VPDImage" || type == "VPDMedia"  || type == "SLGoogleAPIImage" || type == "SLGoogleAPIHTML" ||
       type == "SLAmazonMapImage"){
        sendChatCommand(gMediaCh, llList2String(llParseString2List(val, ["~"], []), 0));
        llSleep(4.0); // show this url for a while at least...
        jump out;
    }

    if (type == "VPDImage"){ //  Show an external patient image on parcel viewer(s)
        gNodeImage = llList2String(llParseString2List(val, ["~"], []), 0);
        option_media();
        llSleep(4.0); // show this url for a while at least...
        jump out;
    }

    if (type == "VPDMedia"){ //  Show an external patient movie on parcel viewer(s)
        gNodeMedia = llList2String(llParseString2List(val, ["~"], []), 0);
        option_media();
        llSleep(4.0); // show this url for a while at least...
        jump out;
    }

    if (type == "SLAnimation"){
        //target = "27811330-3bb6-447e-a2b7-dffd322279a3"; // hard coded key for openSim
        sendChatCommand(gPlayerTrackingObjChannel, target+"~"+type+"~"+name+"~"+ val + "|gla3");
        jump out;
    }

    if (type == "SLBodypart" || type == "SLHud" || type == "SLTexture" || type == "SLPackage"
            || type == "SLLandmark" || type == "SLNotecard" || type == "SLClothing"){

        sendChatCommand(gPlayerTrackingObjChannel, target+"~"+ type+"~"+name); // target=avatar, name should be llGetObjectName()
        jump out;
    }

    if (type == "SLSound" || type == "SLObject" || type == "SLExtFeedObject" || type == "SLParticleSystem"){
            sendChatCommand(gPlayerTrackingObjChannel,
                target +"~" + type +"~" + name + "~" +  val); // targets aren't nec avs, could be: vector<x,y,z>, objectName
        jump out;
    }

    if (type == "SLChat"){
       // llSay(0, "chatting this: "+ val);
        sendChatCommand((integer)target, llList2String(llParseString2List(val, ["~"], []), 0));
        jump out;
    }

    if (type == "SLIM"){
        list parts = llParseString2List(target+"~"+val, ["~"], []);
        llInstantMessage((key)llList2String(parts, 0), llList2String(parts, 1));
        jump out;
    }

    if (type == "RLAnimation"|| type == "RLObject"|| type == "RLChat"|| type == "RLAction"|| type == "RLNotecard"
    ||  type == "RLTexture"|| type == "RLClothing"|| type == "RLIM"|| type == "RLHud"|| type == "RLSys"){

       // sendChatCommand(gPlayerTrackingObjChannel, target+"~"+val);
       // sendChatCommand(gPlayerTrackingObjChannel, target+"~"+ type+"~"+name+"~"+ val); // targets aren't nec avs
       // sendChatCommand(gPlayerTrackingObjChannel, target+"~"+ type+"~"+name);

        sendChatCommand((integer)target, llList2String(llParseString2List(val, ["~"], []), 0));

    }

    @out;
}

// Issue the scene load. displace=TRUE clears the previous scene in one fast OAR
// displacement (holodeck swap); displace=FALSE merges additively. Returns the
// llHTTPRequest key.
key scene_issueSwap(string want, integer displace) {
    gSceneNext = want;
    gSceneLoadDisplace = displace;
    string dispJson = "false";
    if (displace) dispJson = "true";
    gScenePhase = 2;
    return llHTTPRequest(gSceneURL + "/load",
            [HTTP_METHOD, "POST", HTTP_MIMETYPE, "application/json"],
            "{\"filename\":\"" + want + "\",\"displace\":" + dispJson + "}");
}

// Pop the scene we just committed and fire the next archive in a multi-scene
// merge. Queued scenes always merge, whatever their authored displace flag.
sceneContinue() {
    if (llGetListLength(gSceneQueue) > 0) {
        Rq_scene = scene_issueSwap(llList2String(gSceneQueue, 0), FALSE);
        gSceneQueue = llDeleteSubList(gSceneQueue, 0, 0);
        gSceneDisplaces = llDeleteSubList(gSceneDisplaces, 0, 0);
    }
}

resetParserConstants(){
    cNodeId= cSSID;
    cLinkLabel = cNodeLabel;
    knownItems = [cSSID, cNodeName];
    knownSets = [cAsset, cLink, cNodeName, cSIDName ];
}

resetElementsFull(){
    resetElements();
    linkLabels = [];
    linkRefs = [];
}


resetElements(){
    //gSSID = ""; // do we wanna do this?
    gServerType = "";

    gNode = "";
    gNodeLabel = "";
    gScene = "";
    gShell = "";

    //gOptions = [];

    assetTypes = [];
    assetNames = [];
    assetTargets = [];
    assetValues = [];
    assetIds = [];//cAssetId
    assetDisplaces = [];

    gSceneQueue = [];
    gSceneDisplaces = [];

    gNodeDesc= "";
    gNodeImage= "";
    gNodeMedia= "";
    gNodeOptions= "";

}

string ampSepChar = "&amp;";

parseAssets(string body) {
    // Parse assets from new API format: <asset><id>...</id><type>...</type>...</asset>
    string remaining = body;
    integer assetPos = llSubStringIndex(remaining, "<asset>");

    while (assetPos != -1) {
        // Find end of this asset block
        remaining = llGetSubString(remaining, assetPos + 7, -1);
        integer assetEnd = llSubStringIndex(remaining, "</asset>");

        if (assetEnd != -1) {
            string assetBlock = llGetSubString(remaining, 0, assetEnd - 1);

            // Extract id
            integer idStart = llSubStringIndex(assetBlock, "<id>") + 4;
            integer idEnd = llSubStringIndex(assetBlock, "</id>");
            string id = llGetSubString(assetBlock, idStart, idEnd - 1);

            // Extract type
            integer typeStart = llSubStringIndex(assetBlock, "<type>") + 6;
            integer typeEnd = llSubStringIndex(assetBlock, "</type>");
            string type = llGetSubString(assetBlock, typeStart, typeEnd - 1);

            // Extract name
            integer nameStart = llSubStringIndex(assetBlock, "<name>") + 6;
            integer nameEnd = llSubStringIndex(assetBlock, "</name>");
            string name = llGetSubString(assetBlock, nameStart, nameEnd - 1);

            // Extract value
            integer valueStart = llSubStringIndex(assetBlock, "<value>") + 7;
            integer valueEnd = llSubStringIndex(assetBlock, "</value>");
            string value = llGetSubString(assetBlock, valueStart, valueEnd - 1);

            // Extract target
            integer targetStart = llSubStringIndex(assetBlock, "<target>") + 8;
            integer targetEnd = llSubStringIndex(assetBlock, "</target>");
            string target = llGetSubString(assetBlock, targetStart, targetEnd - 1);

            // Extract displace
            integer dispStart = llSubStringIndex(assetBlock, "<displace>") + 10;
            integer dispEnd = llSubStringIndex(assetBlock, "</displace>");
            string displace = llGetSubString(assetBlock, dispStart, dispEnd - 1);

            // Add to lists
            assetIds += [id];
            assetTypes += [type];
            assetNames += [name];
            assetValues += [value];
            assetTargets += [target];
            assetDisplaces += [displace];

            llSay(0, "[CONTROLLER DEBUG] Parsed asset: id=" + id + ", type=" + type + ", name=" + name);

            // Move to next asset
            remaining = llGetSubString(remaining, assetEnd + 8, -1);
            assetPos = llSubStringIndex(remaining, "<asset>");
        } else {
            assetPos = -1;
        }
    }
}

parseFeed(string body){

    list lines = llParseString2List(body, ["\"/>", "/>", "<", ">", "\n"], []);
    // loop through elements
    integer n = llGetListLength(lines);
    integer i;
    for(i = 0; i < n; i++){

        //string line = llToLower(llList2String(lines, i));
        string line = llList2String(lines, i);
        /// if root - new feed
        if(llSubStringIndex(line,cRootNode + " xmlns:xsi") > -1){
            resetElementsFull();
            //return;
        }
        string element = llGetSubString(line, 0, llSubStringIndex(line, " ") - 1);
        line =llGetSubString(line, llStringLength(element) + 1, -1);

        list parts = llParseString2List(line, ["=\"", "\" "], []);
        integer n2 = llGetListLength(parts);
        integer i2;

        for(i2 = 0; i2 < n2; i2 += 2){
            string name = llList2String(parts, i2);
            string value = llList2String(parts, i2 + 1);
            // nodeSets attribs:
            if(element == cAsset){
                //stridedAssetsList  = (stridedAssetsList=[]) + stridedAssetsList + [value];
                //if(name == cAssetType) assetTypes = (assetTypes=[]) + assetTypes + [value];

                if(name == cAssetId) assetIds += [value];

                if(name == cAssetType) assetTypes += [value];

                //if(name == cAssetName) assetNames = (assetNames=[]) + assetNames + [value];
                if(name == cAssetName) assetNames += [value];

                //if(name == cAssetTarget)assetTargets = (assetTargets=[]) + assetTargets + [value];
                if(name == cAssetTarget) assetTargets += [value];

                //if(name == "value") {
                    // llSay(0, "there is a value!" + value );
                    // assetValues = (assetValues=[]) + assetValues + [value];
                    //}
                if(name == "value") assetValues += [value];
            }

            if(element == cLink){

                // if(name == cLinkLabel) linkLabels = (linkLabels=[]) + linkLabels + [value];

                if(name == cLinkLabel) linkLabels += [value];
                // if(name == cLinkRef) linkRefs = (linkRefs=[]) + linkRefs + [value];
                if(name == cLinkRef) linkRefs += [value];
                //llSay(0, "links: " + value);
            }

            // single nodes attribs:
            if(element == cSIDName){
                if(name == cSSID) {
                    if (gSSID == value){
                        llSay(0, "SSIDs match: "+gSSID+". Continuing session...");
                    }else{
                        if (gSSID != ""){ // first timer
                        //llSay(0, "1st request for this session");
                        // node must be == start
                             llSay(0, "SSID 1st set: "+gSSID);
                            gSSID = value;
                        }else{
                            //llSay(0,"gSSID"+gSSID);
                            llSay(0, "SSIDx present: "+value+","+ gSSID+", but does not match. What happened?");
                        }
                    }
                }
                if(name == cServerType) gServerType = value;
            }

            if(element == cNodeName){
                if(name == cNodeId){
                    if (gNode != "")oldNode = gNode;
                    gNode = value;
                }
                if(name == cNodeLabel) gNodeLabel = value;
            }
            // TODO: counters!!
        }

    }
   // llSay(0, "in linkLabels " + llList2CSV(linkLabels));
   // llSay(0, "in linkRefs " + llList2CSV(linkRefs));
   // llSay(0, "in assetTypes " + llList2CSV(assetTypes));
   // llSay(0, "in assetValues " + llList2CSV(assetValues));
   // llSay(0, "in assetTargets " + llList2CSV(assetTargets));
   // llSay(0, "in assetNames " + llList2CSV(assetNames));
 }

 setSharedMediaUrl(string url) {
     llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): link=" + (string)gMediaLink + ", face=" + (string)gMediaFace + ", url=" + url);
     if (url == "") {
         llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): abort (empty url)");
         return;
     }
     if (llSubStringIndex(url, "http") != 0) {
         llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): abort (url does not start with http)");
         return;
     }
     list mediaParams = [
         PRIM_MEDIA_CURRENT_URL, url,
         PRIM_MEDIA_HOME_URL, url,
         PRIM_MEDIA_AUTO_PLAY, TRUE,
         PRIM_MEDIA_AUTO_SCALE, TRUE,
         PRIM_MEDIA_WIDTH_PIXELS, 1024,
         PRIM_MEDIA_HEIGHT_PIXELS, 768,
         PRIM_MEDIA_PERMS_INTERACT, PRIM_MEDIA_PERM_ANYONE,
         PRIM_MEDIA_PERMS_CONTROL, PRIM_MEDIA_PERM_ANYONE
     ];

     integer linkCount = llGetNumberOfPrims();
     integer faceStart = gMediaFace;
     integer faceEnd = gMediaFace;
     if (gMediaFace == -1) {
         faceStart = 0;
         faceEnd = 7;
         llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): face sweep enabled (gMediaFace=-1)");
     }
 
     if (gMediaLink == -1) {
         llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): broadcast mode enabled (gMediaLink=-1)");
         integer link;
         integer face;
         for (link = 1; link <= linkCount; link++) {
             for (face = 0; face <= 7; face++) {
                 integer ok = llSetLinkMedia(link, face, mediaParams);
                 if (ok) {
                     // keep quiet on success
                 }
             }
         }
         llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): broadcast mode done (links=" + (string)linkCount + ")");
         return;
     }
 
     integer face;
     integer usePrimMedia = FALSE;
     if (gMediaLink == LINK_THIS) {
         usePrimMedia = TRUE;
     }
     if (gMediaLink == LINK_ROOT) {
         usePrimMedia = TRUE;
     }
     if (linkCount <= 1 && gMediaLink == 1) {
         usePrimMedia = TRUE;
     }

     for (face = faceStart; face <= faceEnd; face++) {
         if (usePrimMedia) {
             llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): calling llSetPrimMediaParams() face=" + (string)face);
             integer okPrim = llSetPrimMediaParams(face, mediaParams);
             llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): llSetPrimMediaParams return=" + (string)okPrim);
         } else {
             llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): calling llSetLinkMedia() link=" + (string)gMediaLink + ", face=" + (string)face);
             integer okLink = llSetLinkMedia(gMediaLink, face, mediaParams);
             llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): llSetLinkMedia return=" + (string)okLink);
         }
     }
     llSay(0, "[CONTROLLER DEBUG] setSharedMediaUrl(): done");
 }

 string extractTagAttr(string body, string tag, string name) {
    string openTag = "<" + tag + " ";
    integer start = llSubStringIndex(body, openTag);
    if (start == -1) return "";
    integer end = llSubStringIndex(llGetSubString(body, start, -1), ">");
    if (end == -1) return "";
    string tagText = llGetSubString(body, start, start + end);
    string needle = name + "=\"";
    integer at = llSubStringIndex(tagText, needle);
    if (at == -1) return "";
    integer vs = at + llStringLength(needle);
    integer close = llSubStringIndex(llGetSubString(tagText, vs, -1), "\"");
    if (close == -1) return "";
    return llGetSubString(tagText, vs, vs + close - 1);
}

string extractXmlTagValue(string body, string tag) {
     string openTag = "<" + tag + ">";
     string closeTag = "</" + tag + ">";
     integer start = llSubStringIndex(body, openTag);
     if (start == -1) {
         return "";
     }
     start += llStringLength(openTag);
     integer endRel = llSubStringIndex(llGetSubString(body, start, -1), closeTag);
     if (endRel == -1) {
         return "";
     }
     integer end = start + endRel - 1;
     return llStringTrim(llGetSubString(body, start, end), STRING_TRIM);
 }

 list extractXmlOptionValues(string body) {
     list opts = [];
     integer pos = 0;
     while (TRUE) {
         integer rel = llSubStringIndex(llGetSubString(body, pos, -1), "<option ");
         if (rel == -1) {
             rel = llSubStringIndex(llGetSubString(body, pos, -1), "<option>");
         }
         if (rel == -1) {
             jump out;
         }
         integer start = pos + rel;
         integer gtRel = llSubStringIndex(llGetSubString(body, start, -1), ">");
         if (gtRel == -1) {
             jump out;
         }
         integer gt = start + gtRel;
         integer endRel = llSubStringIndex(llGetSubString(body, gt + 1, -1), "</option>");
         if (endRel == -1) {
             jump out;
         }
         integer end = gt + 1 + endRel - 1;
         string opt = llStringTrim(llGetSubString(body, gt + 1, end), STRING_TRIM);
         if (opt != "") {
             opts += [opt];
         }
         pos = end + 10;
     }
     @out;
     return opts;
 }

 sendChatCommand (integer channel, string cmd) {
     if (channel == -11674){
         llInstantMessage(llList2String(llParseString2List(cmd, ["~"], []), 0), llList2String(llParseString2List(cmd, ["~"], []), 1));
     }else{
         if (channel == gPIVOTEChannel && gPIVOTEPrefix != ""){
             cmd = gPIVOTEPrefix+":"+ cmd;
         }
     }
     if (channel == gMediaCh) {
         llSay(0, "[CONTROLLER DEBUG] sendChatCommand(): gMediaCh message=" + cmd);
         if (llSubStringIndex(cmd, "~showbrowser") == -1) {
             setSharedMediaUrl(cmd);
         } else {
             llSay(0, "[CONTROLLER DEBUG] sendChatCommand(): skipping shared-media update (showbrowser command)");
         }
     }
     llSay(channel, cmd);
 }

parserConfig_load(string p, string v) {
    if (p == "xmllabel.RootNode") {
        cRootNode= v;
        jump out;
    }
    if (p == "xmllabel.SIDName") {
        cSIDName = v;
        jump out;
    }
    if (p == "xmlitem.SSID") {
        cSSID= v;
        jump out;
    }
    if (p == "xmllabel.ServerType") {
        cServerType = v;
        jump out;
    }
    if (p == "xmlitem.NodeName") {
        cNodeName = v;
        jump out;
    }
    if (p == "xmllabel.NodeLabel") {
        cNodeLabel = v;
        jump out;
    }
    if (p == "xmlset.Asset") {
        cAsset = v;
        jump out;
    }
    if (p == "xmllabel.AssetType") {
        cAssetType = v;
        jump out;
    }
    if (p == "xmllabel.AssetName") {
        cAssetName = v;
        jump out;
    }
    if (p == "xmllabel.AssetTarget") {
        cAssetTarget = v;
        jump out;
    }
    if (p == "xmlset.Link") {
        cLink = v;
        jump out;
    }
    if (p == "xmllabel.LinkRef") {
        cLinkRef = v;
    }
    @out;

}

config_load(string p, string v) {
    if (p == "gShowNodeLabel") {
        gShowNodeLabel = TRUE;
        if (v == "FALSE") {
            gShowNodeLabel = FALSE;
        }
        jump out;
    }
    if (p == "gShowHUD") {
        gShowHUD = TRUE;
        if (v == "FALSE") {
            gShowHUD = FALSE;
            set_button("hud", "hide");
        } else {
            set_button("hud", "show");
        }
        jump out;
    }
    if (p == "gShowObjects") {
        gShowObjects = TRUE;
        if (v == "FALSE") {
            gShowObjects = FALSE;
            set_button("objects", "hide");
        } else {
            set_button("objects", "show");
        }
        jump out;
    }
    if (p == "gShowSession") {
        gShowSession = FALSE;
        if (v == "TRUE") { gShowSession = TRUE;}
        jump out;
    }
    if (p == "gServiceURL") {
        gServiceURL = v;
        jump out;
    }
    if (p == "gServicePageURL") {
        gServicePageURL = v;
        jump out;
    }
    if (p == "gHelpURL") {
        gHelpURL = v;
        jump out;
    }
    if (p == "gMenuURL") {
        gMenuURL = v;
        jump out;
    }
    if (p == "gUpdatingURL") {
        gUpdatingURL = v;
        jump out;
    }
    if (p == "gQSParserPageURL") {
        gQSParserPageURL = v;
        llSay(0, "[CONTROLLER DEBUG] Config: gQSParserPageURL=" + gQSParserPageURL);
        jump out;
    }
    if (p == "gFilter") {
        gFilter = llEscapeURL(v);
        jump out;
    }
    if (p == "gExerciseList") {
        gExerciseList = v;
        jump out;
    }
    if (p == "gPIVOTEChannel") {
        gPIVOTEChannel = (integer)v;
        jump out;
    }
    if (p == "gPIVOTEPrefix") {
        gPIVOTEPrefix = v;
        jump out;
    }
    if (p == "gMediaCh") {
        gMediaCh = (integer)v;
        llSay(0, "[CONTROLLER DEBUG] Config: gMediaCh=" + (string)gMediaCh);
        jump out;
    }
    if (p == "gMediaFace") {
        gMediaFace = (integer)v;
        llSay(0, "[CONTROLLER DEBUG] Config: gMediaFace=" + (string)gMediaFace);
        jump out;
    }
    if (p == "gMediaLink") {
        gMediaLink = (integer)v;
        llSay(0, "[CONTROLLER DEBUG] Config: gMediaLink=" + (string)gMediaLink);
        jump out;
    }
    if (p == "gQuickStart") {
        gQuickStart=FALSE;
        if (v == "TRUE") { gQuickStart = TRUE;}
        jump out;
    }
    if (p == "gQuickOption") {
        gQuickOption=FALSE;
        if (v == "TRUE") { gQuickOption = TRUE;}
        jump out;
    }

    if (p == "gServiceUID") {
        gServiceUID = v;
        jump out;
    }
    if (p == "gServicePwd") {
        gServicePwd = v;
        jump out;
    }
    if (p == "gTutorGroupID") {
        gTutorGroupID = v;
        jump out;
    }
    if (p == "gControllerName") {
        gControllerName = v;
        jump out;
    }
    if (p == "gStartCommands") {
        gStartCommands = v;
        jump out;
    }
    if (p == "gEndCommands") {
        gEndCommands = v;
        jump out;
    }
    if (p == "gResetCommands") {
        gResetCommands = v;
        jump out;
    }

    if (p == "gHolodeckChatChannel") {
        gHolodeckChatChannel = (integer)v;
        jump out;
    }

    if (p == "gHolodeckAPIChannel") {
        gHolodeckAPIChannel = (integer)v;
    }

    if (p == "gSceneURL") {
        gSceneURL = v;
        jump out;
    }
    @out;

}

option_start(key id) {
    gRestoring = FALSE;   // a fresh run may load its scene
    llSay(0, "[CONTROLLER DEBUG] option_start() called by " + llKey2Name(id));
    sendChatCommand(gPlayerTrackingObjChannel, "reset");
    sendChatCommand(gPIVOTEChannel, gResetCommands);
    resetElementsFull();
    // Generate a session ID if not already set
    if (gSSID == "") {
        gSSID = llMD5String((string)llGetUnixTime() + (string)llGetOwner(), 0);
    }
    string url = nodeURL("1")+"?sessionId="+gSSID; // Start with node 1
    llSay(0, "[CONTROLLER DEBUG] Requesting node from: " + url);
    llSay(0, "[CONTROLLER DEBUG] URL length: " + (string)llStringLength(url));
    llSay(0, "[CONTROLLER DEBUG] About to call llHTTPRequest...");
    Rq_getpage = llHTTPRequest(url, [HTTP_METHOD, "GET"], "");
    llSay(0, "[CONTROLLER DEBUG] HTTP request returned, ID: " + (string)Rq_getpage);
    if (Rq_getpage == NULL_KEY) {
        llSay(0, "[CONTROLLER DEBUG] ERROR: llHTTPRequest returned NULL_KEY!");
    } else {
        llSay(0, "[CONTROLLER DEBUG] Waiting for http_response event...");
    }
}

// The node URL for a fetch. With a map chosen at the booth the slug scopes the
// route so the learner runs the scenario they picked; without one the legacy
// /api/node/ base resolves the catalog's current map.
string nodeURL(string node) {
    if (gMapSlug != "") {
        return "http://127.0.0.1:8080/ariadne/api/map/" + llEscapeURL(gMapSlug) + "/node/" + node;
    }
    return cTestURL + node;
}

// ---- session identity that survives a reload ------------------------------

persistState() {
    if (gSSID == "") {
        llSay(0, "[CONTROLLER DEBUG] persistState(): skipped, no session id yet");
        return;
    }
    if (gCurrentNode == "") {
        llSay(0, "[CONTROLLER DEBUG] persistState(): skipped, no node rendered yet (gNode='" + gNode + "')");
        return;
    }
    string user = "";
    if (gUserKey != NULL_KEY) user = (string)gUserKey;
    string desc = STATE_TAG + "|" + gSSID + "|" + gCurrentNode + "|" + user + "|" + gMapSlug;
    if (desc == llGetObjectDesc()) {
        llSay(0, "[CONTROLLER DEBUG] persistState(): already stored: " + desc);
        return;
    }
    llSetObjectDesc(desc);
    llRegionSay(gStateChannel, "BW|" + desc);
    llSay(0, "[CONTROLLER DEBUG] persistState(): wrote '" + desc + "', readback='" + llGetObjectDesc() + "', pushed to bracelet");
}

list readState() {
    string desc = llGetObjectDesc();
    llSay(0, "[CONTROLLER DEBUG] readState(): desc='" + desc + "'");
    if (llGetSubString(desc, 0, llStringLength(STATE_TAG)) != STATE_TAG + "|") {
        llSay(0, "[CONTROLLER DEBUG] readState(): no state tag, starting from nothing");
        return ["", "", "", ""];
    }
    list parts = llParseStringKeepNulls(llGetSubString(desc, llStringLength(STATE_TAG) + 1, -1), ["|"], []);
    integer n = llGetListLength(parts);
    if (n != 3 && n != 4) {
        llSay(0, "[CONTROLLER DEBUG] readState(): bad field count " + (string)n + " in '" + desc + "'");
        return ["", "", "", ""];
    }
    if (n == 3) parts += [""];   // legacy line had no slug: adopt an empty one
    return parts;
}

// Re-request the node the prim was showing. A new session is started only when
// the prim carries no state at all, so neither a reload nor a click can drop
// the user back to node 1, and no new session id is minted.
resumeState(integer startIfEmpty) {
    list saved = readState();
    string ssid = llList2String(saved, 0);
    string node = llList2String(saved, 1);
    if (ssid == "" || node == "") {
        if (startIfEmpty) {
            llSay(0, "[CONTROLLER DEBUG] resumeState(): no saved session, starting fresh");
            option_start(NULL_KEY);
        } else {
            llSay(0, "[CONTROLLER DEBUG] resumeState(): no saved session yet");
        }
        return;
    }
    if (node == "finish") node = "1";   // a finished run restarts at the root node
    gSSID = ssid;
    string user = llList2String(saved, 2);
    if (user != "" && (key)user != NULL_KEY) gUserKey = (key)user;
    string slug = llList2String(saved, 3);
    if (slug != "") gMapSlug = slug;   // a fresh booth pick survives a restore that carries no slug yet
    gCurrentNode = node;
    resetElementsFull();
    llSay(0, "[CONTROLLER DEBUG] resumeState(): ssid=" + gSSID + " node=" + node);
    gRestoring = TRUE;
    Rq_getpage = llHTTPRequest(nodeURL(node) + "?sessionId=" + gSSID, [HTTP_METHOD, "GET"], "");
}

// The path taken on script start and on region start. A prim that was saved
// with state comes back on the node it was showing. A prim with no saved state
// starts a run rather than sitting blank, so a load oar never needs a click.
restoreOrStart() {
    // The worn bracelet is the authoritative store; it survives OAR loads.
    // Ask it first, then give it a short window to answer before falling back
    // to the state this prim carried in its own description.
    gBraceletSettled = FALSE;
    llSetTimerEvent(gStateWait);
    llRegionSay(gStateChannel, "BQ|" + (string)llGetKey());
    llSay(0, "[CONTROLLER DEBUG] restoreOrStart(): asked bracelet for session");
}

// The no-bracelet path: restore whatever this prim's own description kept, or
// start a fresh run so a reloaded prim never needs a click to show a card.
restoreFromOwnState() {
    list saved = readState();
    string ssid = llList2String(saved, 0);
    string node = llList2String(saved, 1);
    if (ssid == "" || node == "") {
        llSay(0, "[CONTROLLER DEBUG] restoreFromOwnState(): nothing saved, starting a fresh run");
        option_start(NULL_KEY);
        return;
    }
    resumeState(FALSE);
}

option_text() {
    llSay(0, "[CONTROLLER DEBUG] option_text(): localtext_len=" + (string)llStringLength(localtext));
    llSay(0, "[CONTROLLER DEBUG] option_text(): gOptions_len=" + (string)llGetListLength(gOptions) + ", gOptions=" + llList2CSV(gOptions));
    sendChatCommand(gMediaCh, gQSParserPageURL + "?dtext="
    + llGetSubString(llEscapeURL(localtext), 0, 66)+"&doptions=" /// **** truncating text to display in opensim/SL
    + llEscapeURL(llList2CSV(gOptions))); // page with doc.write() JS, presents QS params
}

option_media() {
    string mediaurl = "";

    if (gNodeImage != "") {
        mediaurl = gNodeImage;
    } else {
        if (gNodeMedia != "") {
            mediaurl =gNodeMedia;
        }
    }
    sendChatCommand(gMediaCh, mediaurl);
}

option_back() {
    integer canGoBack = FALSE;
    if (gUseNewParser) urlroot = cTestURL;
    if (oldNode != ""){
        integer n = llGetListLength(linkLabels);
        integer i;

        for(i = 0; i < n; i++){

            if (oldNode == llList2String(linkRefs,i)){
                canGoBack = TRUE;
            }
        }
    }else{
        llSay(0, "There is no record of a previous node");
    }

    if (canGoBack){

        Rq_getnode = llHTTPRequest(urlroot+"&linkid="+oldNode+
        "&sessid="+gSSID, [HTTP_METHOD, "GET"], "");
    }else{
        llSay(0, "You cannot go back to the "+oldNode+" node from this one (" + gNode + " node)");
    }
}

option_help() {
    sendChatCommand(gMediaCh, gHelpURL);
}

option_menu() {
    sendChatCommand(gMediaCh, gMenuURL);
}

option_showbrowser(key id) {
    sendChatCommand(gMediaCh, (string)id + "~showbrowser");
}

option_options(key id) {
    integer l = llGetListLength(gOptions);
    //    integer i;
    if ((gQuickOption) && (l==1)) {
        option_option(0);
    } else {
        sendChatCommand(gMediaCh, gQSParserPageURL + "?options="+ llEscapeURL(llList2CSV(gOptions)));
    }
    //gOptions = [];
}

option_option(integer num) {
    //todo: must have a session id and oldNode by now!
    sendChatCommand(gPlayerTrackingObjChannel, "reset");
    list o = gOptions;
    integer l = llGetListLength(o);

    if (llList2String(o, 0) != "") {

        sendChatCommand(gMediaCh, gQSParserPageURL + "?options=Updating...");

        string nodeName = llList2String(o, 1);

        if (gUseNewParser) nodeName = llList2String(linkRefs, num); // is it that easy? must we subt by 1
        //llSay(0, "nodeName: "+nodeName + " - "+(string)llGetListLength(linkRefs) + " - "+ llList2CSV(linkRefs));
        if (nodeName == "") {
            // an empty ref means the <link> parse produced no targets; requesting
            // /api/node/ only earns a 404 and leaves the face on "Updating..."
            llSay(0, "[CONTROLLER DEBUG] option_option(" + (string)num + "): no link ref; linkRefs=" +
                llList2CSV(linkRefs) + ", linkLabels=" + llList2CSV(linkLabels));
            sendChatCommand(gMediaCh, gQSParserPageURL + "?options=" + llEscapeURL("No link target for option " + (string)num));
            return;
        }

        if (nodeName == "_start") {
            nodeName = "";
            option_start(NULL_KEY);
            nodeName = "";
        } else if (nodeName == "_more") {
            gOffset += gBlock;
            nodeName = "";
            //if (gUseNewParser) urlroot = cTestURL + "1.xml";
            Rq_getpage = llHTTPRequest(urlroot+"&api=list&offset="+(string)gOffset+
            "&block="+(string)gBlock+"&filter="+gFilter+"&avail="+llEscapeURL(gExerciseList),
            [HTTP_METHOD, "GET"], "");
        } else {
            if (nodeName != "") {
                gCase = nodeName;
                if (gUseNewParser) {
                    // the new API takes the node id in the path; the legacy
                    // &api=shownode shape only earns a 400 from it
                    Rq_getnode = llHTTPRequest(nodeURL(llEscapeURL(nodeName)) + "?sessionId=" + gSSID +
                        "&owner=" + llEscapeURL(llKey2Name(llGetOwner())), [HTTP_METHOD, "GET"], "");
                } else {
                    nodeName = llEscapeURL(nodeName);
                    //if (gUseNewParser) urlroot = cTestURL + "1.xml";
                    Rq_getnode = llHTTPRequest(urlroot+"&api=shownode&av="+llEscapeURL(llKey2Name(gUserKey))+
                    "&case="+nodeName, [HTTP_METHOD, "GET"], "");
                }
            }
        }
    }
    linkLabels = [];
    linkRefs = [];
    gOptions = [];
}

set_button(string btn, string cond) {
    //llMessageLinked(LINK_SET, 0, btn+"_"+cond, NULL_KEY);
}

// ******** END FUNCTIONS ********

default {
    state_entry()
    {
        state load_config;
    }
}

state findingPlayers {
    state_entry() {

        string obj2Scan = "nosm bracelet 2.0"; // should be in config notecard

        //llListenRemove(lh);
        lh = llListen(gSignupObjChannel, "", NULL_KEY, "");
        sendChatCommand(gSignupObjChannel, obj2Scan+"~10.0"); // object scan for, the radius

        // state active;

    }

    listen(integer channel, string name, key id, string msg) {
        // each person returned is wearing a nossum_bracelet, then you're sent an end of msg file (Signup machine not yet implemented: TODO):

        // TODO: bracelet must pass in owner key on wear/register
        gPlayerAgentKeyList =["phantomKey"] + gPlayerAgentKeyList;
        gPlayerList = [llKey2Name("phantomKey")] +gPlayerList;
        state active;

        if (channel==gSignupObjChannel){
            if (msg != "EOM"){
                gPlayerList = (gPlayerList=[]) + gPlayerList + [name];
                //gPlayerList += name;
                list parts = llParseString2List(msg, ["~"], []);
                gPlayerRoleList = [llList2String(parts, 0)] + gPlayerRoleList;
                gPlayerAgentKeyList = [(key)llList2String(parts, 1)]+gPlayerAgentKeyList;
            }else{
                state active;
            }
        }
    }

}

state sceneLocked   {
    state_entry() {

        integer sceneRezzed = FALSE;

        while (!sceneRezzed)
        {

            if (llSubStringIndex(gCurrentSceneStatus, "REZZED_SCENE") > -1)
            {
                sceneRezzed = TRUE;
                gCurrentSceneStatus = "";
            }
            else
            {
                llSleep(0.5);
            }
        }
        state active;

    }

    listen(integer channel, string name, key id, string msg) {

        if (channel==gHolodeckChatChannel){
            gCurrentSceneStatus = msg;
        }
    }

}

state load_config
{
    state_entry()
    {
        sendChatCommand(0, "Please wait, loading configuration data ...");
        // A newline inside a string literal sends dtext%0A...=Updating... to the
        // media page; the option path already uses the clean ?options form.
        sendChatCommand(gMediaCh, gQSParserPageURL + "?options=Updating...");
        sendChatCommand(gPIVOTEChannel, gResetCommands);

        if (llGetInventoryType(gXMLConfigCard) != INVENTORY_NOTECARD || llGetInventoryType(gConfigCard) != INVENTORY_NOTECARD)
        {
            //has no notecard!
            //blow a gasket here?
            sendChatCommand(0, "no configuration assigned to this controller!");
        }else{

            gXMLParserLine = 0;
            XMLParser_getLine = llGetNotecardLine(gXMLConfigCard, gXMLParserLine);
            resetParserConstants();

            gLine = 0;
            Ds_getLine = llGetNotecardLine(gConfigCard, gLine);
        }

        urlroot = gServiceURL+"?op=sl&wl=sl";
        urlroot += "&uid="+llEscapeURL(gServiceUID);
        urlroot += "&pwd="+llEscapeURL(gServicePwd);
        urlroot += "&controller="+llEscapeURL(gControllerName);
        urlroot += "&tutor="+llEscapeURL(gTutorGroupID);

        sendChatCommand(gMediaCh, gQSParserPageURL + "?dtext=Ready!");
    }

    dataserver(key query_id, string data) {
        if (query_id == Ds_getLine) {
            list l;
            string param;
            string value;
            if (data != EOF) {
                if ((llSubStringIndex(data, "//") == 0) || (llSubStringIndex(data, "=") == -1)) {
                    // comment or invalid
                } else {
                    // valid
                    l = llParseString2List(data, ["="], []);
                    param = llList2String(l, 0);
                    value = llList2String(l, 1);
                    config_load(param, value);
                }
                // next line
                Ds_getLine = llGetNotecardLine(gConfigCard, ++gLine);
            } else {
                sendChatCommand(0, "[CONTROLLER DEBUG] Config loaded. Scanning for registered players...");
                llSay(0, "[CONTROLLER DEBUG] Transitioning to active state");
                //state findingPlayers;
                state active;
            }
        } else {
            if (query_id == XMLParser_getLine){
                list l2;
                string param2;
                string value2;
                if (data != EOF) {
                    if ((llSubStringIndex(data, "//") == 0) || (llSubStringIndex(data, "=") == -1)) {
                        // comment or invalid
                    } else {
                        // valid
                        l2 = llParseString2List(data, ["="], []);
                        param2 = llList2String(l2, 0);
                        value2 = llList2String(l2, 1);
                        parserConfig_load(param2, value2);
                    }
                    // next line
                    XMLParser_getLine = llGetNotecardLine(gXMLConfigCard, ++gXMLParserLine);
                }
            }
        }
    }

    http_response(key request_id, integer status, list metadata, string body) {
        llSay(0, "[CONTROLLER DEBUG] HTTP response in load_config state - ignoring");
    }
}

state active
{
    state_entry() {

        // reset listener
        llListenRemove(lh);
        llListenRemove(lhd);
        // llListenRemove(lhc);

        // TODO: need to llListen on all the channels, poseball, bracelet, etc, not just pivote
        lh = llListen(gPIVOTEChannel, "", NULL_KEY, "");

        lhd = llListen(gHolodeckChatChannel, "", NULL_KEY, "");
        lhc = llListen(gStateChannel, "", NULL_KEY, ""); // controller <-> bracelet handshake

        // Restore the node the prim was showing; a prim with nothing saved
        // starts a run so the face is never blank and no click is needed.
        restoreOrStart();

    }

    // The script comes back here with empty globals after a load oar or a
    // region restart. Restore the saved node and re-issue the media so the
    // card is on the prim without anyone touching it.
    changed(integer change) {
        if (change & CHANGED_REGION_START) {
            llSay(0, "[CONTROLLER DEBUG] region started, restoring display");
            restoreOrStart();
        }
    }

    timer() {
        llSetTimerEvent(0.0);
        if (gBraceletSettled) {
            llSay(0, "[CONTROLLER DEBUG] timer(): bracelet already answered, ignoring");
            return;
        }
        llSay(0, "[CONTROLLER DEBUG] timer(): no bracelet answer, restoring from prim");
        restoreFromOwnState();
    }

    touch_start(integer num_detected) {
        // A click refreshes the current node. It must never restart the run:
        // option_start() mints a new session and jumps to node 1.
        key toucher = llDetectedKey(0);
        llSay(0, "[CONTROLLER DEBUG] Touch detected from " + llKey2Name(toucher));
        // Allow owner or any user if gUserKey not yet set
        if (toucher == llGetOwner() || gUserKey == NULL_KEY) {
            llSay(0, "[CONTROLLER DEBUG] Touch authorized, restoring the current node");
            gUserKey = toucher;
            resumeState(TRUE);
        } else {
            llSay(0, "[CONTROLLER DEBUG] Touch denied - not owner or registered user");
        }
    }

    listen(integer channel, string name, key id, string msg) {
        if (channel == gStateChannel) {
            if (llSubStringIndex(msg, "BS|") == 0) {
                string desc = llGetSubString(msg, 3, -1);
                gBraceletSettled = TRUE;
                llSetTimerEvent(0.0);
                if (llGetSubString(desc, 0, 2) == STATE_TAG + "|") {
                    llSay(0, "[CONTROLLER DEBUG] adopting bracelet session: " + desc);
                    llSetObjectDesc(desc);
                    resumeState(FALSE);
                } else {
                    llSay(0, "[CONTROLLER DEBUG] bracelet has no session, restoring from prim");
                    restoreFromOwnState();
                }
            }
            return;
        }
        if (llSubStringIndex(msg, "map=") == 0) {
            gMapSlug = llGetSubString(msg, 4, -1);
            llSay(0, "[CONTROLLER DEBUG] map selected at the booth: '" + gMapSlug + "'");
            return;
        }
        integer update = FALSE;
        gUserKey = id;
        if (llSubStringIndex(msg, "user=") == 0) {
            integer amp = llSubStringIndex(msg, "&");

            amp--;
            gUserKey = (key)llGetSubString(msg, 5, amp);
            id = gUserKey;
            amp += 2;
            msg = llGetSubString(msg, amp, -1);
            llOwnerSay((string)gUserKey+" = "+llKey2Name(id)+" leaving "+msg);
        }
        if (msg == "start") {
            option_start(NULL_KEY);
        }
        if (msg == "reset") {
            // A reset must break the run: clear the authoritative bracelet session
            // and this prim's own state so the next boot starts truly fresh.
            llSetObjectDesc("");
            llRegionSay(gStateChannel, "BC|");
            state load_config;
        }
        if (msg == "options") {
            option_options(id);
        }
        if (llSubStringIndex(msg, "option=") != -1) {
            //llSay(0, msg);
            integer num = (integer) llGetSubString(msg, 7, -1);
            option_option(num);
        }
        if (msg == "text") {
            option_text();
        }
        if (msg == "media") {
            option_media();
        }
        if (msg == "back") {
            option_back();
        }

        if (msg == "menu") {
            option_menu();
        }
        if (msg == "help") {
            option_help();
        }
        if (msg == "hardreset") {
            // Same as reset, but also restart the script from scratch.
            llSetObjectDesc("");
            llRegionSay(gStateChannel, "BC|");
            llResetScript();
        }
        if (llSubStringIndex(msg, "node=") == 0) {
            msg = llGetSubString(msg, 5, -1);
            //llSay(0, "heard "+msg);
            update = TRUE;
        }

        if (update) {
            // fetch next scene
            //llWhisper(0, "Fetching Node "+msg+" from web ...");

            // /ariadne/updating is not served by the app (404); the show.html
            // page with ?options=Updating... is what the option path already uses.
            sendChatCommand(gMediaCh, gQSParserPageURL + "?options=Updating...");
            msg = llEscapeURL(msg);

            if (gUseNewParser) urlroot = cTestURL;

            resetElementsFull();
            string stxt = "";
            if (gSSID != "" ) {
                stxt = "&sessid="+gSSID;
            }

            key thisowner = llGetOwner();
            string avname = llKey2Name(thisowner);
            if (gUseNewParser) {
                Rq_getnode = llHTTPRequest(nodeURL(msg)+"?sessionId="+gSSID+"&owner="+avname, [HTTP_METHOD, "GET"], "");
            } else {
                Rq_getnode = llHTTPRequest(urlroot+msg+"?sessionId="+gSSID+"&owner="+avname, [HTTP_METHOD, "GET"], "");
            }
        }

        if (channel==gHolodeckChatChannel){
            gCurrentSceneStatus = msg;
        }
    }

    http_response(key request_id, integer status, list metadata, string body) {
        if (request_id == Rq_scene) {
            llSay(0, "[CONTROLLER DEBUG] scene swap HTTP " + (string)status);
            if (status == 200 && gSceneNext != "") {
                if (!gSceneLoadDisplace) {
                    gLoadedScenes += [gSceneNext];     // merge: remember it
                } else {
                    gLoadedScenes = [gSceneNext];      // displace: wiped all predecessors
                }
            }
            gSceneNext = "";                       // done or failed: reset the transition
            gScenePhase = 0;
            sceneContinue();
            return;
        }
        llSay(0, "[CONTROLLER DEBUG] *** HTTP_RESPONSE EVENT TRIGGERED ***");
        llSay(0, "[CONTROLLER DEBUG] Request ID: " + (string)request_id);
        llSay(0, "[CONTROLLER DEBUG] Expected ID: " + (string)Rq_getpage);
        llSay(0, "[CONTROLLER DEBUG] Match: " + (string)(request_id == Rq_getpage));
        llSay(0, "[CONTROLLER DEBUG] HTTP Response received - Status: " + (string)status + ", Body length: " + (string)llStringLength(body));
        if (status != 200) {
            llSay(0, "[CONTROLLER DEBUG] ERROR - HTTP Status " + (string)status);
            llSay(0, "[CONTROLLER DEBUG] Response body: " + llGetSubString(body, 0, 200));
            return;
        }
        string errorTXT = "";
        //gOptions = [];
        parseAssets(body);
        parseFeed(body);
        if (gNode != "") {
            gCurrentNode = gNode;   // resetElements() clears gNode at the end
        }
        // Write the prim before any asset runs. A scene asset makes the app
        // snapshot the region while this script is still inside the response;
        // if the write came after, the snapshot carried the previous node.
        persistState();
        // Only a restore of the saved node is action-free. A link click asks
        // for its own node through Rq_getnode, so it still runs its actions.
        integer restoring = gRestoring && (request_id == Rq_getpage);
        gRestoring = FALSE;
        llSay(0, "[CONTROLLER DEBUG] after parse: gNode='" + gNode + "', gCurrentNode='" + gCurrentNode +
            "', gSSID='" + gSSID + "', localtext_len=" + (string)llStringLength(localtext));

        if (localtext == "") {
            // <contentText> is the tag-stripped projection; printing the markup
            // from <content> is what put literal <p><span ...> on the prim.
            string pageText = extractXmlTagValue(body, "contentText");
            string contentText = extractXmlTagValue(body, "content");
            if (pageText != "") {
                localtext = pageText;
                llSay(0, "[CONTROLLER DEBUG] extracted <contentText>: " + llGetSubString(localtext, 0, 120));
            } else if (contentText != "") {
                localtext = contentText;
                llSay(0, "[CONTROLLER DEBUG] extracted <content>: " + llGetSubString(localtext, 0, 120));
            } else {
                llSay(0, "[CONTROLLER DEBUG] extracted <content>: (empty)");
            }
        }

        gPage = "node";
        gNodeMedia = "";
        gNodeImage = "";
        gTextImageURL = extractTagAttr(body, "textImage", "src");
        gTextImageSeconds = (integer)extractTagAttr(body, "textImage", "seconds");
        if (gTextImageURL != "") {
            llSay(0, "[CONTROLLER DEBUG] <textImage>: " + gTextImageURL);
        }


        integer nAssets = llGetListLength(assetTypes);

        // Build orderedAssets from parsed assets (new API format)
        orderedAssets = assetIds;
        integer n = llGetListLength(orderedAssets);
        integer i;

        llSay(0, "[CONTROLLER DEBUG] Number of assets in sequence: " + (string)n);

        // run the assets in order
        n = llGetListLength(orderedAssets);
        llSay(0, "[CONTROLLER DEBUG] Total assets to process: " + (string)n);
        for(i = 0; i < n; i++){
            string id = llList2String(orderedAssets, i);
            string value = getAssetAttribValById(id, "value");
            string type = getAssetAttribValById(id, "type");
            llSay(0, "[CONTROLLER DEBUG] Processing asset " + (string)i + ": type=" + type + ", value=" + llGetSubString(value, 0, 50));

            string dtext = "";
            string device = "";

            if(llToLower(type)=="vpdtext"){
                //llSay(0,"******** IN VPDTEXT: "+value );

                dtext = value;
                // trims that id stuff off the front end...
                //dtext = llGetSubString(dtext, llSubStringIndex(dtext, "]]]]")+4, -1);
            }

            if(llToLower(type)=="slanimation"){
            //    llSay(0,"******** IN slanimation: "+value );
            }

            if (dtext != "") {
                // check device
                if (device == "") {
                   // llSay(0, "detex: "+dtext);
                    //localtext = localtext + dtext + ". ";
                    localtext = dtext;
                    llSay(0, "[CONTROLLER DEBUG] parseFeed(): localtext set to: " + llGetSubString(localtext, 0, 120));
                } else {
                    // assume at beginning
                    sendChatCommand(gPIVOTEChannel, "<device>"+device+"</device>"+dtext);
                }
            }

            integer done = FALSE;
            // todo: if image does not begin with http, add prefix
            if (llToLower(type) == "vpdimage") {
                gNodeImage =  value;
                dtext = "";
                //set_media(gNodeImage);
                done = TRUE;
                set_button("media", "show");
            }

            if (llToLower(type) == "vpdmedia") {
                gNodeMedia = value;
                dtext = "";
                //set_media(gNodeMedia);
                done = TRUE;
                set_button("media", "show");

            }

            if (llToLower(type) == "scene") {
                string want = llStringTrim(value, STRING_TRIM);
                if (restoring) {
                    llSay(0, "[CONTROLLER DEBUG] restore: showing node, not re-running scene action '" + want + "'");
                } else if (want != "" && llListFindList(gLoadedScenes, [want]) < 0 && llListFindList(gSceneQueue, [want]) < 0 && gScenePhase == 0) {
                    // queue for a grouped load; the merge/displace choice is made once,
                    // after the whole node's scene set is known
                    gSceneQueue += [want];
                    if (getAssetAttribValById(id, "displace") == "true") {
                        gSceneDisplaces += ["true"];
                    } else {
                        gSceneDisplaces += ["false"];
                    }
                }
                done = TRUE;
            }

            if(llGetSubString( llToLower(type), 0, 1 ) == "sl"){
              //  llSay(0,"******** about to assign: "+type+value + name + getAssetAttribValByName(name, "target") );
                assignSL(type, getAssetAttribValById(id, "target"), getAssetAttribValById(id, "name"), value, 0 );
            }

            if (gNode == "finish") {
                sendChatCommand(gPIVOTEChannel, gEndCommands);
                if (gPIVOTEPrefix == "") {
                    sendChatCommand(gPIVOTEChannel, "<device>"+device+"</device>"+dtext);
                } else {
                    sendChatCommand(gPIVOTEChannel, gPIVOTEPrefix+":"+"<device>"+device+"</device>"+dtext);
                }
                if (gShowSession) {
                    llSay(0, "Please note that your Session ID was " + (string)gSSID +
                    ". Please make a note of it as you may need it for later assessment or review.");
                }

            }

        }
        // Fire this node's scenes. A lone displace scene wipes every predecessor;
        // otherwise every scene merges (a node with several scenes stacks them all).
        integer nScenes = llGetListLength(gSceneQueue);
        if (nScenes > 0 && gScenePhase == 0) {
            integer leadDisplace = (nScenes == 1 && llList2String(gSceneDisplaces, 0) == "true");
            Rq_scene = scene_issueSwap(llList2String(gSceneQueue, 0), leadDisplace);
            gSceneQueue = llDeleteSubList(gSceneQueue, 0, 0);
            gSceneDisplaces = llDeleteSubList(gSceneDisplaces, 0, 0);
        }
        set_button("options", "show");
        if (llGetListLength(linkLabels) > 0) {
            gOptions = linkLabels;
        } else {
            gOptions = extractXmlOptionValues(body);
        }
        llSay(0, "[CONTROLLER DEBUG] post-parse: linkLabels_len=" + (string)llGetListLength(linkLabels) + ", linkLabels=" + llList2CSV(linkLabels));
        llSay(0, "[CONTROLLER DEBUG] post-parse: linkRefs_len=" + (string)llGetListLength(linkRefs) + ", linkRefs=" + llList2CSV(linkRefs));
        llSay(0, "[CONTROLLER DEBUG] post-parse: gOptions_len=" + (string)llGetListLength(gOptions) + ", gOptions=" + llList2CSV(gOptions));

        if (gTextImageURL != "") {
            // the renderer already laid the node text out as a 4:3 card; give the
            // media face that image instead of the show.html text page
            sendChatCommand(gMediaCh, gTextImageURL);
        } else {
            option_text();
        }

        @errorCatch;
        if (errorTXT != ""){
            sendChatCommand(gMediaCh, gQSParserPageURL + "?options="+errorTXT);
        }
        resetElements(); // does not reset links
        orderedAssets = [];
    }

    link_message(integer sender_num, integer num, string str, key id) {

        integer done = FALSE;
        gUserKey = id;

        if (str == "start") {
            done = TRUE;
            option_start(NULL_KEY);
        }
        if (str == "reset") {
            done = TRUE;
            state load_config;
        }

        if (str == "options") {
            done = TRUE;
            option_options(id);
        }
        if (str == "text") {
            done = TRUE;
            option_text();
        }

        if (str == "media") {
            option_media();
            done = TRUE;
        }
        if (str == "back") {
            option_back();
            done = TRUE;
        }

        if (str == "help") {
            done = TRUE;
            option_help();
        }
        if (str == "menu") {
            done = TRUE;
            option_menu();
        }

        if (str == "option") {
            option_option(num);
        }
        if (str == "hud") {
            llGiveInventory(id, "PIVOTE HUD Player 1.0");
        }
        if (str == "objects") {
            llGiveInventory(id, gObjectBox);

        }
        if (str == "showbrowser") {
            option_showbrowser(gUserKey);
        }
        if (str == "hardreset") {
            llResetScript();
        }

        if (str == "playerAgentKey"){
            PlayerAgentKey = id;
        }

        if (str == "patientAgentKey"){
            PatientAgentKey = id;
        }

    }

}