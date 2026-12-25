# CezsHelper Discord bot

A SkyBlock tracker with real slash commands: `/link`, `/stats`, `/methods`, `/files`, `/daily`, `/unlink`, `/help`.

## Set up (once)

1. At https://discord.com/developers/applications, create an application. Open **Bot**, press **Reset Token** and copy the token.
2. At https://developer.hypixel.net, make a new Hypixel key. Choose **Personal API Key**, because development keys expire.
3. [Deploy to Vercel](https://vercel.com/new/clone?repository-url=https%3A%2F%2Fgithub.com%2Fcezstm%2FCezsHelper%2Ftree%2Fdiscord-bot%2Fbot&project-name=cezshelper-bot&repository-name=cezshelper-bot&env=DISCORD_TOKEN,HYPIXEL_KEY&envDescription=Bot%20token%20from%20Discord%2C%20and%20your%20Hypixel%20API%20key&stores=%5B%7B%22type%22%3A%22integration%22%2C%22integrationSlug%22%3A%22upstash%22%2C%22productSlug%22%3A%22upstash-kv%22%2C%22protocol%22%3A%22storage%22%7D%5D). Paste the token into `DISCORD_TOKEN` and the key into `HYPIXEL_KEY`, and accept the Upstash Redis store.
4. Open your new site and tap **Finish setup**, then **Add to Discord**.

Never put the token or key in this repository or in a chat.

## Notes

- Cards are public in the home channel and private everywhere else. Set `HOME_CHANNEL_ID` in Vercel to change the home channel.
- Daily updates post between 18:00 and 19:00 UTC on Vercel's free plan.
- Money methods come from OutcroCalculator's public list. `src/methods.ts` holds the rules that match them to an account.
- After changing `src`, run `npm install` and `npm run bundle`, then commit `api`.
