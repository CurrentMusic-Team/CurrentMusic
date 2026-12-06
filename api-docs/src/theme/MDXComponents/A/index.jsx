import React from 'react';
import OriginalMDXA from '@theme-original/MDXComponents/A';

export default function MDXA(props) {
  // pathname:// disables SPA navigation, but Docusaurus still adds baseUrl.
  // These links address the origin root, including /app/, /cm/ and static files.
  return <OriginalMDXA {...props}
    {...(props.href?.startsWith('pathname:///') ? {autoAddBaseUrl: false} : {})} />;
}
