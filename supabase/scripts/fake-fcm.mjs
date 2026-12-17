// Stands for Google in push.sh: signs tokens, accepts messages, and refuses "gone-phone".
import { createVerify, generateKeyPairSync } from "node:crypto";
import { appendFileSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";

const folder = process.argv[2];
const { publicKey, privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });

const server = createServer((request, response) => {
  let body = "";
  request.on("data", (chunk) => (body += chunk)).on("end", () => {
    const answer = (status, content) => response.writeHead(status).end(JSON.stringify(content));
    if (request.url === "/token") {
      const [header, claims, signature] = new URLSearchParams(body).get("assertion").split(".");
      const valid = createVerify("RSA-SHA256").update(`${header}.${claims}`)
        .verify(publicKey, signature, "base64url");
      return valid ? answer(200, { access_token: "fake", expires_in: 3600 }) : answer(401, {});
    }
    if (request.headers.authorization !== "Bearer fake") return answer(401, {});
    const { message } = JSON.parse(body);
    if (message.token === "gone-phone") return answer(404, { error: { status: "NOT_FOUND" } });
    appendFileSync(`${folder}/sent`, JSON.stringify(message) + "\n");
    answer(200, { name: "fake" });
  });
});
server.listen(0, () => {
  const url = `http://host.docker.internal:${server.address().port}`;
  const account = {
    project_id: "fake",
    client_email: "push@fake",
    private_key: privateKey.export({ type: "pkcs8", format: "pem" }),
    token_uri: `${url}/token`,
  };
  writeFileSync(`${folder}/env`, `FCM_URL=${url}\nFIREBASE_SERVICE_ACCOUNT='${JSON.stringify(account)}'\n`);
});
