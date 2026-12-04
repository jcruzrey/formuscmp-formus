<#import "/layout/base.ftl" as l>
<#-- a command's data may hold lists and objects (field errors, a report): an answer without a page of its own must still be shown, never turned into "invalid request" -->
<#macro valor v><#if v?is_sequence><#list v as x><@valor x!"" /><#sep>, </#list><#elseif v?is_hash_ex><#list v?keys as k2><#if k2?is_string>${k2}: <@valor (v[k2])!"" /><#sep>; </#if></#list><#elseif v?is_boolean>${v?c}<#elseif v?is_number>${v?c}<#else>${v?string}</#if></#macro>
<@l.page title="">
<div class="container section">
  <#if (errorMessages![])?has_content><div class="alert alert-bad" role="alert"><div><#list errorMessages as e>${e}<#sep><br></#list></div></div></#if>
  <#if (data!{})?has_content><div class="card"><dl class="kv"><#list data as k, v><dt>${k}</dt><dd><@valor v!"" /></dd></#list></dl></div></#if>
</div>
</@l.page>
