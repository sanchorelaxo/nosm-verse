integer gSignupObjChannel = -8787;
integer gPIVOTEChannel = 687686; // the controller's listen channel (shared with the bracelet)
integer button_channel = 8793;
integer quickPlay = 1; // where just showing up makes you eligible
integer gPageSize = 9; // maps per llDialog page; a single page shows no nav buttons

string Rq_register;
string Rq_signup;
string Rq_maps;
key currentSignupUserKey;

list gMapSlugs;  // slug per map, same order as gMapNames
list gMapNames;  // display name per map, shown as the dialog buttons
integer gPage = 0; // page index of the dialog currently shown

vector getObjectPositionVector(string objName){
    return <0,0,0>;
}

// Pull the value out of a fragment returned by llParseString2List over a
// `"key":"` separator: the fragment starts with the value and ends at its
// closing quote, so the first `"`-delimited field is the value itself.
string firstQuoted(string frag) {
    return llList2String(llParseString2List(frag, ["\""], []), 0);
}

// Split the /api/maps JSON array ( [{"slug":..,"name":..}, ..] ) into the two
// parallel lists the picker pages over, in the server's name order. Built on
// llParseString2List because this OpenSim build has no llJson* functions, and
// split per-field so a comma inside a map name cannot break the pairing.
parseMaps(string body) {
    list slugs = llParseString2List(body, ["\"slug\":\""], []);
    list names = llParseString2List(body, ["\"name\":\""], []);
    gMapSlugs = [];
    gMapNames = [];
    integer i;
    for (i = 1; i < llGetListLength(slugs); i++) {
        string slug = firstQuoted(llList2String(slugs, i));
        string name = firstQuoted(llList2String(names, i));
        if (slug != "" && name != "") {
            gMapSlugs += [slug];
            gMapNames += [name];
        }
    }
}

// Offer the current page of map names. Nine map buttons plus up to two nav
// buttons stays under llDialog's twelve-button cap; one page hides nav.
showPage() {
    integer total = llGetListLength(gMapNames);
    if (total == 0) {
        llDialog(currentSignupUserKey, "No maps are published yet.", ["OK"], button_channel);
        return;
    }
    integer pages = (total + gPageSize - 1) / gPageSize;
    if (gPage >= pages) gPage = pages - 1;
    integer first = gPage * gPageSize;
    integer last = first + gPageSize - 1;
    if (last >= total) last = total - 1;
    list buttons = [];
    integer i;
    for (i = first; i <= last; i++) {
        buttons += [llList2String(gMapNames, i)];
    }
    if (pages > 1) {
        if (gPage > 0) buttons = ["prev"] + buttons;
        if (gPage < pages - 1) buttons += ["next"];
    }
    llDialog(currentSignupUserKey, "Choose a map (page " + (string)(gPage + 1) + " of " + (string)pages + ")", buttons, button_channel);
}

default
{
    state_entry()
    {
        llListen(button_channel, "", NULL_KEY, "");
        llListen(gSignupObjChannel, "", NULL_KEY, "");
    }

    touch_start(integer total_number)
    {
        currentSignupUserKey = llDetectedKey(0);

        if (!quickPlay){
            llSay(0, "sending plyr="+ llKey2Name(currentSignupUserKey)+"&plyrK="+(string)currentSignupUserKey);

            // add user to gPlayerList in Controller script
            llSay(gSignupObjChannel, "plyr=" + llKey2Name(currentSignupUserKey) + "&plyrK=" + (string)currentSignupUserKey );

            list buttons = ["signup","unsubscribe"];
            llDialog(currentSignupUserKey, "Sign-up?", buttons, button_channel);
        }else{
            llSay(0, "key: "+(string)currentSignupUserKey );
            // 1. offer the published maps; the bracelet is handed out once one is picked
            gMapSlugs = [];
            gMapNames = [];
            gPage = 0;
            Rq_maps = llHTTPRequest("http://127.0.0.1:8080/ariadne/api/maps", [HTTP_METHOD,"GET"], "");
        }
    }

    http_response(key request_id, integer status, list metadata, string body) {

        if (request_id == Rq_maps){
            if (status == 200){
                parseMaps(body);
                showPage();
            } else {
                llSay(0, "Map list is unavailable right now (" + (string)status + ").");
            }
            return;
        }

        if (Rq_signup == request_id || request_id == Rq_register){
            if (llSubStringIndex(body, "ENLISTED") > -1){
                // give id?
                // give bracelet from inventory

                llGiveInventory(currentSignupUserKey, "nossum regional hospital bracelet 0.4");
                llInstantMessage(currentSignupUserKey, "nossum regional hospital bracelet 0.4 has been added to your inventory. "
                +"Attach it to your LEFT hand to enable it. Note: you must has RestrainedLife enabled. The bracelet only works on nossum island!");
            }

            if (llSubStringIndex(body,"REJECTED") > -1){
                llSay(0, "Sorry, we've either exceeded maximum capacity for this game, have shut "
                +"down the server or have found your avatar name on our banned list.");
            }
            // done with key
            currentSignupUserKey = NULL_KEY;
        }
    }

    listen(integer channel, string name, key id, string msg) {

        if (channel == button_channel){ // buttons from llDialog
            if (msg == "next"){
                gPage++;
                showPage();
                return;
            }
            if (msg == "prev"){
                gPage--;
                if (gPage < 0) gPage = 0;
                showPage();
                return;
            }
            // a map name was picked: announce its slug and register as before
            integer idx = llListFindList(gMapNames, [msg]);
            if (idx != -1){
                string slug = llList2String(gMapSlugs, idx);
                llSay(0, "Selected map: " + msg);
                llRegionSay(gPIVOTEChannel, "map=" + slug);
                Rq_register = llHTTPRequest("http://127.0.0.1:8080/ariadne/Users?action=register&aKey=" + (string)currentSignupUserKey + "&av="
                +llEscapeURL(llKey2Name(currentSignupUserKey)), [HTTP_METHOD,"POST"], "");
                return;
            }
            // fall back to the non-quickplay sign-up path
            Rq_signup = llHTTPRequest("http://127.0.0.1:8080/ariadne/Users?api=" + msg+"&av="+llEscapeURL(llKey2Name(currentSignupUserKey)), [HTTP_METHOD,"POST"], "");
        }

        if (channel == gSignupObjChannel){
            //sendChatCommand(gSignupObjChannel, "nossum regional hospital bracelet 0.2~10.0"); // object scan for, the radius
            list parts = llParseString2List(msg, ["~"], []);
            if (llSubStringIndex((string)llList2String(parts, 0), "bracelet") > -1){
                //llSensor(llList2String(parts, 0), "","", (float)llList2String(parts, 1), TWO_PI);
            }
        }

    }

}
