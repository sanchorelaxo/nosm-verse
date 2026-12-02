// media_relay.lsl - Ariadne Media Relay Object for OpenSimulator
//
// Displays media (images, videos, web pages) on parcel media.
// Listens on channel -63342 (gMediaCh) for media URLs from the controller.
//
// Supported media types:
//   - Images (JPG, PNG, GIF, BMP, TGA)
//   - Videos (MP4, WebM, OGG)
//   - Web pages (HTML)
//   - Maps (Google Maps, SL Maps)
//
// Usage:
//   1. Rez a prim in the region
//   2. Add this script to the prim
//   3. Ensure the prim is owned by the parcel owner
//   4. The controller.lsl will send media URLs on channel -63342
//
// The last url is kept in the prim description so a load oar or a region
// restart brings the parcel media back without anyone touching the prim.

integer gMediaCh = -63342;

// Media type constants
string MEDIA_TYPE_IMAGE = "image/jpeg";
string MEDIA_TYPE_HTML = "text/html";
string MEDIA_TYPE_VIDEO = "video/mp4";
string MEDIA_TYPE_PNG = "image/png";

// The prim description carries the last url: A1M|<url>
string LAST_TAG = "A1M|";

string mediaTypeFor(string url)
{
    string lowerUrl = llToLower(url);

    if (llSubStringIndex(lowerUrl, ".jpg") != -1 ||
        llSubStringIndex(lowerUrl, ".jpeg") != -1)
    {
        return MEDIA_TYPE_IMAGE;
    }
    if (llSubStringIndex(lowerUrl, ".png") != -1)
    {
        return MEDIA_TYPE_PNG;
    }
    if (llSubStringIndex(lowerUrl, ".mp4") != -1)
    {
        return MEDIA_TYPE_VIDEO;
    }
    if (llSubStringIndex(lowerUrl, ".webm") != -1)
    {
        return "video/webm";
    }
    if (llSubStringIndex(lowerUrl, ".ogv") != -1 ||
        llSubStringIndex(lowerUrl, ".ogg") != -1)
    {
        return "video/ogg";
    }
    if (llSubStringIndex(lowerUrl, ".gif") != -1)
    {
        return "image/gif";
    }
    if (llSubStringIndex(lowerUrl, ".bmp") != -1)
    {
        return "image/bmp";
    }
    return MEDIA_TYPE_HTML;
}

// Send a command list the sim can parse. PARCEL_MEDIA_COMMAND_SIZE takes TWO
// integers (width, height); giving it one makes the command loop run off its
// argument list, land on a string and throw InvalidCastException, which kills
// the script until it is reset.
applyParcelMedia(string url)
{
    string mediaType = mediaTypeFor(url);

    llParcelMediaCommandList([
        PARCEL_MEDIA_COMMAND_DESC, "Ariadne Media",
        PARCEL_MEDIA_COMMAND_SIZE, 1024, 768,
        PARCEL_MEDIA_COMMAND_TYPE, mediaType,
        PARCEL_MEDIA_COMMAND_URL, url
    ]);

    llSetTexture(TEXTURE_MEDIA, ALL_SIDES);
}

persistLast(string url)
{
    string desc = LAST_TAG + url;
    if (desc != llGetObjectDesc())
    {
        llSetObjectDesc(desc);
    }
}

string readLast()
{
    string desc = llGetObjectDesc();
    if (llGetSubString(desc, 0, 3) != LAST_TAG)
    {
        return "";
    }
    return llGetSubString(desc, 4, -1);
}

// Clear media display
clearParcelMedia()
{
    llParcelMediaCommandList([
        PARCEL_MEDIA_COMMAND_URL, "",
        PARCEL_MEDIA_COMMAND_DESC, ""
    ]);
    llSetTexture(TEXTURE_BLANK, ALL_SIDES);
    llSetObjectDesc("");
    llOwnerSay("Media cleared");
}

// Re-apply the stored url after a region reload, with no fresh message needed.
replay()
{
    string url = readLast();
    if (url == "")
    {
        llOwnerSay("Media Relay ready on channel " + (string)gMediaCh + " (nothing to replay)");
        return;
    }
    applyParcelMedia(url);
    llOwnerSay("Media replayed: " + url);
}

setParcelMedia(string url)
{
    if (url == "")
    {
        clearParcelMedia();
        return;
    }
    persistLast(url);
    applyParcelMedia(url);
    llOwnerSay("Media set: " + url + " (type: " + mediaTypeFor(url) + ")");
}

default
{
    state_entry()
    {
        llListen(gMediaCh, "", NULL_KEY, "");
        llSetText("Ariadne Media Relay", <1,1,1>, 1.0);
        replay();
    }

    on_rez(integer param)
    {
        replay();
    }

    changed(integer change)
    {
        if (change & CHANGED_REGION_START)
        {
            replay();
        }
    }

    listen(integer channel, string name, key id, string msg)
    {
        if (channel == gMediaCh)
        {
            setParcelMedia(msg);
        }
    }

    touch_start(integer total_number)
    {
        llSay(0, "Ariadne Media Relay listening on channel " + (string)gMediaCh);
    }
}
