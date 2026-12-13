/**
 * 把单换行保留成硬换行
 *
 * GFM 的规则是「段落内的单换行 = 空格」，于是一段逐行输出的文本（目录树、字段清单、天气明细）
 * 会被压成一大段，模型明明分了行，页面上却挤在一起。
 * 这个插件把 text 节点里的 \n 拆成独立文本 + break 节点，交给 mdast-util-to-hast 渲染成 <br>。
 *
 * 只处理 text 节点，code / inlineCode 有 value 但没有 children，天然不受影响，
 * 代码块里的换行由 <pre> 自己负责。
 */
interface MdNode {
  type?: string;
  value?: string;
  children?: MdNode[];
}

function walk(node?: MdNode) {
  if (!node?.children?.length) {
    return;
  }
  const next: MdNode[] = [];
  for (const child of node.children) {
    if (child.type === "text" && typeof child.value === "string" && child.value.includes("\n")) {
      const parts = child.value.split("\n");
      parts.forEach((part, index) => {
        if (index > 0) {
          next.push({ type: "break" });
        }
        if (part.length > 0) {
          next.push({ type: "text", value: part });
        }
      });
      continue;
    }
    walk(child);
    next.push(child);
  }
  node.children = next;
}

export function remarkSoftBreaks() {
  return (tree: MdNode) => {
    walk(tree);
  };
}
