# Let Claude use your phone: step by step

After this, you can say things like "Open Spotify" or "What's on my screen?" during a Hey Echo call, and Claude does it on your phone.
You don't need any technical knowledge. You copy four things and paste each one in the right place.

**Before you start:** Hey Echo is installed and answers when you say your phrase. If not, do [Install](../README.md#install) first.

| You will copy | From | Into | Is it secret? |
| --- | --- | --- | --- |
| Your **address** | ngrok | Hey Echo | No |
| Your **token** | ngrok | Hey Echo | **Yes** |
| Your **link** | Hey Echo | Claude | No |
| Your **key** | Hey Echo | Claude | **Yes** |

ngrok is a free service that gives your phone its own internet address, so that Claude can find it.
Names and addresses in the pictures are examples. Yours will be different.

## Part 1: Get your address and token from ngrok

**1.** On your phone, open **Hey Echo**, then **Phone control**. Turn on **Let Claude use my phone**, then tap **Get address** (1 in the picture).

<img src="phone-control/1-phone-control.png" width="300" alt="Hey Echo's Phone control page, with the buttons Get address and Get token">

**2.** ngrok opens in your browser. Make a free account, or log in if you have one.
Each phone needs its own address. If you already use ngrok for another phone, don't use that phone's address again.

<img src="phone-control/2-ngrok-sign-up.png" width="300" alt="ngrok's sign-up page">

**3.** Find your address on the **Domains** page. It ends in `.ngrok-free.dev` or similar. Hold your finger on it and copy it.
If you see another page, go back to Hey Echo and tap **Get address** again.

<img src="phone-control/3-ngrok-address.png" width="600" alt="ngrok's Domains page, with the address marked">

**4.** Go back to Hey Echo. Under **Connection to Claude**, next to **Internet address**, tap **Add**, paste the address and save it.

**5.** Tap **Get token** (2 in the first picture). ngrok shows your token, also called *authtoken*. Copy it.

<img src="phone-control/4-ngrok-token.png" width="500" alt="Drawing of ngrok's token page with a Copy button">

**6.** Go back to Hey Echo. Next to **ngrok token**, tap **Add**, paste the token and save it.

**7.** Wait a few seconds. Hey Echo should now say **Connected**. If it doesn't, the line below it says what is missing.

<img src="phone-control/5-connected.png" width="300" alt="Hey Echo says Connected. Below are the buttons Copy link and Copy key">

## Part 2: Add your phone to Claude

Do this part in your **phone's browser** if you can, because you can then paste straight from Hey Echo.
Use the same Claude account as in the Claude app on your phone.

**8.** In Hey Echo, tap **Copy link** (1 in the picture above).

**9.** Open [claude.ai/customize/connectors](https://claude.ai/customize/connectors). Choose **Add**, then **Add custom connector**.

**10.** Paste the link into **Server URL** (1). It starts with `https://` and ends with `/mcp`. Then choose **Continue** (2).
Claude shows a warning for every connector that Anthropic has not checked. This one leads to your own phone.

<img src="phone-control/6-add-connector.png" width="600" alt="Claude's Add custom connector window with the link in Server URL">

**11.** Go to Hey Echo, tap **Copy key**, and come back to Claude. Fill in the page like this:

1. **Name:** `My phone`
2. **Sign-in method:** API key
3. **API key:** paste the key
4. **Send as:** Authorization: Bearer
5. Choose **Add**.

<img src="phone-control/7-key.png" width="500" alt="Drawing of the fields: name, sign-in method, API key and Send as">

*If your page asks for a **request header** instead: the name is `Authorization`. The value is the word `Bearer`, a space, and then your key.*

**12.** Open your new connector and choose **Permissions**. Here you decide what Claude may do without asking you first.
With **Always allow** for both groups (1 and 2), Claude does what you say at once. That includes sending and deleting, also when it
misheard you. If you are not sure, leave it as it is: Claude then asks you.

<img src="phone-control/8-permissions.png" width="600" alt="The connector's Permissions page in Claude">

## Part 3: Try it

Unlock your phone, say your phrase, and ask: **"What's on my screen?"** Claude should tell you what it sees.

The first time, Claude may ask if it can use each tool, even with "Always allow". This is a
[known Claude issue](https://github.com/anthropics/claude-ai-mcp/issues/1245).

## If something doesn't work

| What you see | What to do |
| --- | --- |
| "Add your ngrok address and token" | One of them is missing. Do steps 3 to 6 again. |
| "Turn on Let Claude use my phone" | Turn on the switch at the top of **Phone control**. |
| "ngrok did not accept the token" | Copy the token again (step 5), then tap **Change** next to **ngrok token**. |
| "Hey Echo is off" | Turn Hey Echo on at the top of the app. |
| Claude can't add the connector | Check that Hey Echo says **Connected**, that the link ends with `/mcp`, and that you copied the whole key. |
| Claude says it can't use the phone | It only works during a Hey Echo call, while the phone is unlocked. |
| Claude won't let you add another connector | Claude's free plan allows [one custom connector](https://support.claude.com/en/articles/11175166-get-started-with-custom-connectors-using-remote-mcp). |

## Keep it safe

- Never give your **token** or **key** to anyone, and don't show them in a screenshot. Whoever has the key can use your phone during a call.
- **Did someone see your key?** Tap **New** next to **Key** in Hey Echo. The old key stops working at once. Then put the new one into Claude.
- **Want to stop?** Turn off **Let Claude use my phone**. Claude can't reach your phone until you turn it on again.
